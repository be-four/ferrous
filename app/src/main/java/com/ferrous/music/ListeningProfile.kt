package com.ferrous.music

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import org.json.JSONObject

internal class ListeningProfile(
    private val context: Context,
    private val design: () -> Design,
    private val search: (String, (Result<List<ArtistChoice>>) -> Unit) -> Unit,
    name: String,
    genres: List<String>,
    artists: List<String>
) {
    private val ui get() = design()
    private val colors get() = ui.colors
    private val handler = Handler(Looper.getMainLooper())
    private val types = listOf("Hindi film", "Indie", "Pop", "Hip-hop", "Rock", "Acoustic",
        "Electronic", "R&B", "Classical", "Punjabi", "Tamil", "Marathi")
    private var name = name
    private val genres = genres.toMutableSet()
    private val artists = artists.toMutableSet()
    private var query = ""
    private var selectionVersion = 0
    private var debounce: Runnable? = null
    var step = 0
        private set

    fun back(): Boolean {
        if (step == 0) return false
        step--
        return true
    }

    fun bind(body: LinearLayout, redraw: () -> Unit, finish: (String, List<String>, List<String>) -> Unit) {
        body.addView(ui.gap(19))
        val panel = ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(colors.panel2, colors.panel)).apply { cornerRadius = context.dp(24f) }
            ui.pad(this, 20)
        }
        body.addView(panel)
        val progress = ui.row()
        repeat(3) { index ->
            progress.addView(View(context).apply {
                background = ui.shape(if (index <= step) colors.accent else colors.line, 3)
            }, LinearLayout.LayoutParams(0, context.dp(3), 1f).apply {
                if (index < 2) marginEnd = context.dp(6)
            })
        }
        panel.addView(progress)
        panel.addView(ui.gap(20))
        panel.addView(ui.tag(listOf("YOUR PROFILE", "YOUR MUSIC", "YOUR ARTISTS")[step]))
        panel.addView(ui.gap(10))
        panel.addView(ui.text(listOf("What should we call you?", "What do you listen to?",
            "Who do you play on repeat?")[step], 30, weight = true).apply { typeface = ui.manrope })
        panel.addView(ui.gap(8))
        panel.addView(ui.text(listOf("We’ll use your name to greet you on Home.",
            "Pick up to five styles to shape your first mixes.", "Pick up to eight artists to guide your first recommendations.")[step],
            14, colors.muted))
        body.addView(ui.gap(18))
        when (step) {
            0 -> {
                val nameBox = field("First name", name, 32) { name = it }
                nameBox.imeOptions = EditorInfo.IME_ACTION_NEXT
                nameBox.setOnEditorActionListener { _, action, _ ->
                    if (action != EditorInfo.IME_ACTION_NEXT) return@setOnEditorActionListener false
                    move(body, redraw)
                    true
                }
                body.addView(nameBox, LinearLayout.LayoutParams(MATCH, context.dp(54)))
            }
            1 -> {
                types.chunked(2).forEach { group ->
                    val row = ui.row()
                    group.forEach { genre ->
                        val choice = ui.text(genre, 15, weight = true).apply {
                            gravity = Gravity.CENTER_VERTICAL
                            ui.pad(this, 13, 10)
                            mark(this, genre in genres)
                            ui.tap(this, 14) {
                                toggle(genres, genre, 5)
                                mark(this, genre in genres)
                            }
                        }
                        row.addView(choice, LinearLayout.LayoutParams(0, context.dp(52), 1f).apply {
                            if (group.first() == genre) marginEnd = context.dp(8)
                        })
                    }
                    body.addView(row)
                    body.addView(ui.gap(8))
                }
            }
            else -> artists(body)
        }
        body.addView(ui.gap(17))
        body.addView(ui.button(if (step == 2) "Finish setup" else "Continue", solid = true) {
            if (step == 2) {
                hideKeyboard(body)
                selectionVersion++
                finish(name.trim(), genres.toList(), artists.toList())
            } else move(body, redraw)
        }, LinearLayout.LayoutParams(MATCH, context.dp(50)))
        body.addView(ui.gap(6))
        if (step > 0) {
            body.addView(ui.button("Back", icon = "back") { back(); redraw() },
                LinearLayout.LayoutParams(WRAP, context.dp(44)))
        }
    }

    private fun artists(body: LinearLayout) {
        val results = ui.column()
        body.addView(field("Search an artist", query, 80) {
            query = it.trim()
            debounce?.let(handler::removeCallbacks)
            val generation = ++selectionVersion
            if (query.length < 2) {
                showArtists(results, initialArtists())
            } else {
                val value = query
                results.removeAllViews()
                results.addView(ui.loading("Finding artists…"))
                debounce = Runnable {
                    search(value) { result ->
                        if (!results.isAttachedToWindow || generation != selectionVersion) return@search
                        val found = result.getOrDefault(emptyList())
                        val choices = (found + initialArtists().filter { it.name.contains(value, true) })
                            .distinctBy { it.name.lowercase(Locale.ROOT) }.take(8)
                        showArtists(results, choices)
                        if (choices.isEmpty()) {
                            val message = if (result.isFailure) "Artist search is unavailable." else "No matching artists."
                            results.addView(ui.text(message, 14, colors.muted))
                        }
                    }
                }.also { handler.postDelayed(it, 380) }
            }
        }, LinearLayout.LayoutParams(MATCH, context.dp(52)))
        body.addView(ui.gap(9))
        body.addView(results)
        showArtists(results, initialArtists())
    }

    private fun portraitKey(name: String): String =
        name.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private val portraits by lazy {
        runCatching {
            val data = JSONObject(context.assets.open("onboarding-artists.json").bufferedReader().use { it.readText() })
            data.keys().asSequence().associate { portraitKey(it) to data.getString(it) }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun initialArtists(): List<ArtistChoice> {
        val regional = context.resources.configuration.locales[0].country == "IN" ||
            genres.any { it in setOf("Hindi film", "Punjabi", "Tamil", "Marathi") }
        val suggestions = if (regional) listOf("Arijit Singh", "Shreya Ghoshal", "Pritam", "A. R. Rahman",
            "KK", "Shankar Mahadevan") else listOf("Taylor Swift", "Billie Eilish", "SZA",
            "The Weeknd", "Coldplay", "Daft Punk")
        return (artists.toList() + suggestions).distinctBy(::portraitKey).take(8).map { ArtistChoice(it, portraits[portraitKey(it)].orEmpty()) }
    }

    private fun showArtists(parent: LinearLayout, choices: List<ArtistChoice>) {
        parent.removeAllViews()
        choices.forEach { artist ->
            val row = ui.row().apply { ui.pad(this, 10, 5) }
            val portrait = FrameLayout(context).apply {
                background = ui.shape(colors.panel2, 40)
                clipToOutline = true
                addView(ui.text(artist.name.take(1).uppercase(Locale.ROOT), 15, colors.accent, true).apply {
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(MATCH, MATCH))
                if (artist.art.isNotBlank()) {
                    portraits[portraitKey(artist.name)] = artist.art
                    addView(ui.art(artist.art, 40), FrameLayout.LayoutParams(MATCH, MATCH))
                }
            }
            row.addView(portrait, LinearLayout.LayoutParams(context.dp(38), context.dp(38)))
            row.addView(ui.gap(10))
            val title = ui.text(artist.name, 14, weight = true)
            row.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
            val action = ui.text("+", 18, colors.accent, weight = true)
            row.addView(action)
            fun update() {
                val selected = artist.name in artists
                mark(row, selected)
                action.text = if (selected) "✓" else "+"
                row.contentDescription = artist.name
            }
            update()
            ui.tap(row, 14) {
                toggle(artists, artist.name, 8)
                update()
            }
            parent.addView(row, LinearLayout.LayoutParams(MATCH, context.dp(46)).apply { bottomMargin = context.dp(6) })
        }
    }

    private fun mark(view: View, selected: Boolean) {
        view.isSelected = selected
        view.background = ui.shape(if (selected) colors.panel2 else colors.panel, 14,
            if (selected) colors.accent else colors.line)
    }

    private fun toggle(set: MutableSet<String>, value: String, limit: Int) {
        if (!set.remove(value) && set.size < limit) set.add(value)
    }

    private fun move(body: LinearLayout, redraw: () -> Unit) {
        hideKeyboard(body)
        step++
        redraw()
    }

    private fun hideKeyboard(view: View) {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun field(placeholder: String, initial: String, limit: Int, onChange: (String) -> Unit) =
        EditText(context).apply {
            setSingleLine()
            setTextColor(colors.ink)
            setHintTextColor(colors.muted)
            hint = placeholder
            textSize = 17f
            typeface = ui.manrope
            filters = arrayOf(InputFilter.LengthFilter(limit))
            background = ui.shape(colors.panel, 14, colors.line)
            ui.pad(this, 14, 6)
            setText(initial)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    onChange(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
}
