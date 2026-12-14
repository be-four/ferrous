package com.ferrous.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews

class MiniWidget : FerrousWidget()
class StudioWidget : FerrousWidget()
class QueueWidget : FerrousWidget()
class CoverWidget : FerrousWidget()
class DeckWidget : FerrousWidget()
class BrowseWidget : FerrousWidget()

open class FerrousWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.refresh(context.applicationContext, true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action in listOf("play","next","previous")) {
            if (Widgets.command?.invoke(action!!) != true) {
                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        } else super.onReceive(context, intent)
    }
}

internal object Widgets {
    var command: ((String) -> Boolean)? = null
    var playing = false
    private var last: List<Any?>? = null
    private val layouts = mapOf(MiniWidget::class.java to R.layout.fw_mini,
        StudioWidget::class.java to R.layout.fw_studio, QueueWidget::class.java to R.layout.fw_queue,
        CoverWidget::class.java to R.layout.fw_cover, DeckWidget::class.java to R.layout.fw_deck,
        BrowseWidget::class.java to R.layout.fw_browse)
    private const val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun refresh(context: Context, force: Boolean = false) {
        val track = PlaybackView.pending ?: PlaybackView.track
        val next = PlaybackView.queue.firstOrNull() ?: PlaybackView.suggestion
        val state = listOf(track?.id, track?.art, playing, next?.id, command != null)
        if (!force && state == last) return
        last = state
        val manager = AppWidgetManager.getInstance(context)
        fun page(name: String) = PendingIntent.getActivity(context, name.hashCode(),
            Intent(context, MainActivity::class.java).putExtra("widgetPage", name)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags)
        fun control(action: String) = if (track == null || command == null) page("Home")
            else PendingIntent.getBroadcast(context, action.hashCode(), Intent(context, MiniWidget::class.java).setAction(action), flags)
        val artwork = mutableListOf<Pair<IntArray, RemoteViews>>()
        for ((type, layout) in layouts) {
            val ids = manager.getAppWidgetIds(ComponentName(context, type))
            if (ids.isEmpty()) continue
            val view = RemoteViews(context.packageName, layout)
            view.setOnClickPendingIntent(R.id.fw_root, page(if (track != null) "Player" else "Home"))
            if (layout == R.layout.fw_browse) {
                for ((id, label) in mapOf(R.id.fw_search to "Search", R.id.fw_discover to "Discover",
                        R.id.fw_library to "Library", R.id.fw_offline to "Downloads"))
                    view.setOnClickPendingIntent(id, page(label))
            } else {
                if (layout != R.layout.fw_deck) {
                    view.setTextViewText(R.id.fw_title, track?.let { PlayerTitle.parse(it.title).song } ?: "Ferrous")
                    view.setTextViewText(R.id.fw_artist, track?.artist ?: "Tap to open")
                }
                if (layout == R.layout.fw_queue) {
                    view.setTextViewText(R.id.fw_upcoming, next?.title ?: "Open queue")
                    view.setOnClickPendingIntent(R.id.fw_upcoming, page("Queue"))
                }
                if (layout == R.layout.fw_studio || layout == R.layout.fw_deck)
                    view.setOnClickPendingIntent(R.id.fw_previous, control("previous"))
                view.setImageViewResource(R.id.fw_play, if (playing) R.drawable.fw_pause else R.drawable.fw_play)
                view.setContentDescription(R.id.fw_play, if (playing) "Pause" else "Play")
                view.setOnClickPendingIntent(R.id.fw_play, control("play"))
                view.setOnClickPendingIntent(R.id.fw_next, control("next"))
                if (layout in listOf(R.layout.fw_mini, R.layout.fw_studio, R.layout.fw_cover))
                    artwork.add(ids to view)
            }
            manager.updateAppWidget(ids, view)
        }
        if (artwork.isNotEmpty() && track != null && track.art.isNotBlank()) {
            Art.bitmap(context.applicationContext, track.art) { bitmap ->
                if (last !== state) return@bitmap
                val small = Bitmap.createScaledBitmap(bitmap, 240, 240, true)
                for ((ids, view) in artwork) {
                    view.setImageViewBitmap(R.id.fw_cover, small)
                    manager.updateAppWidget(ids, view)
                }
            }
        }
    }
}
