package com.ferrous.music

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal class PlayerLyrics(
    context: Context,
    private val design: Design,
    private val follow: Boolean,
    private val lyricSizeSp: Int,
    private val seek: (Long) -> Unit,
    private val importFile: () -> Unit
) : LinearLayout(context) {
    private val colors = design.colors
    private var cues = emptyList<Pair<Long, TextView>>()
    private var active = -1
    private var scroll: ScrollView? = null
    private var manualUntil = 0L
    private var recenter = false
    private var position = 0L

    init {
        orientation = VERTICAL
        design.pad(this, 13, 8)
        background = design.shape(colors.panel, 22, colors.line)
    }

    fun show(data: TrackLyrics?, loading: Boolean) {
        removeAllViews()
        cues = emptyList()
        active = -1
        scroll = null
        manualUntil = 0
        recenter = false
        val bar = design.row()
        val status = when {
            data?.timed == true -> "Synced lyrics"
            !data?.lines.isNullOrEmpty() -> "Lyrics · untimed"
            else -> "Lyrics"
        }
        bar.addView(design.text(status, 12, colors.accent, true), LayoutParams(0, WRAP, 1f))
        bar.addView(design.button("Import") { importFile() })
        addView(bar)
        if (data == null || data.lines.isEmpty()) {
            addView(if (loading) design.loading("Looking for lyrics…")
                else design.text("Lyrics aren’t available for this track.", 15, colors.muted))
            return
        }

        val transcript = design.column().apply {
            if (!data.timed) gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val scroller = ScrollView(context).apply {
            isFillViewport = !data.timed
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(transcript, android.widget.FrameLayout.LayoutParams(MATCH, WRAP))
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        view.parent.requestDisallowInterceptTouchEvent(true)
                        manualUntil = SystemClock.uptimeMillis() + 4_000
                        recenter = true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.parent.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
        addView(scroller, LayoutParams(MATCH, 0, 1f))
        scroll = scroller
        if (data.timed) {
            scroller.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                val height = bottom - top
                if (height > 0 && height != oldBottom - oldTop) {
                    transcript.setPadding(0, height / 2, 0, height / 2)
                    recenter = true
                }
            }
        }
        cues = buildList {
            data.lines.forEach { line ->
                val text = design.text(line.words, this@PlayerLyrics.lyricSizeSp, colors.muted, true)
                text.gravity = android.view.Gravity.CENTER
                text.textAlignment = View.TEXT_ALIGNMENT_CENTER
                text.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                text.includeFontPadding = true

                text.setPadding(context.dp(3), context.dp(6), context.dp(3), context.dp(6))
                text.setLineSpacing(context.dp(1.5f), 1f)
                transcript.addView(text, LayoutParams(MATCH, WRAP))
                line.timeMs?.let { time ->
                    add(time to text)
                    design.tap(text, 8) {
                        seek(time)
                        manualUntil = 0
                        recenter = true
                    }
                }
            }
        }
        val footer = design.row()
        footer.addView(design.text(data.source, 10, colors.muted).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(0, WRAP, 1f))
        if (data.timed) footer.addView(design.button("Current line") {
            manualUntil = 0
            recenter = true
            sync(position, force = true)
        })
        addView(footer)
    }

    fun sync(positionMs: Long, force: Boolean = false) {
        position = positionMs
        val index = cues.indexOfLast { it.first <= positionMs }
        val changed = active != index
        if (changed) {
            cues.getOrNull(active)?.second?.setTextColor(colors.muted)
            active = index
            cues.getOrNull(index)?.second?.setTextColor(colors.ink)
        }
        if (!(force || (follow && (changed || recenter))) || SystemClock.uptimeMillis() < manualUntil) return
        val scroller = scroll ?: return
        val line = cues.getOrNull(index.coerceAtLeast(0))?.second
        scroller.post {
            if (SystemClock.uptimeMillis() < manualUntil || !isAttachedToWindow || scroll !== scroller || active != index) return@post
            val top = if (line == null) 0 else (line.top - (scroller.height - line.height) / 2).coerceAtLeast(0)
            if (design.motion && changed && !force && index > 0) scroller.smoothScrollTo(0, top) else scroller.scrollTo(0, top)
        }
        recenter = false
    }
}
