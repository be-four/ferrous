package com.ferrous.music

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.net.URL

internal fun color(hex: String) = Color.parseColor(hex)
internal fun Context.dp(size: Int) = (size * resources.displayMetrics.density + .5f).toInt()
internal fun Context.dp(size: Float) = size * resources.displayMetrics.density
internal const val MATCH = -1
internal const val WRAP = -2

internal class Palette(val light: Boolean, accentName: String = "lavender", theme: String = "dark") {
    private val surfaces = when (theme) {
        "oled" -> listOf("#000000", "#111113", "#222225", "#72727C")
        "midnight" -> listOf("#0B1422", "#142136", "#20324B", "#596E8D")
        "forest" -> listOf("#0D1915", "#16261E", "#253B2E", "#54725E")
        "plum" -> listOf("#1B1120", "#2A1C31", "#3B2945", "#805F89")
        "mist" -> listOf("#EAF1F6", "#F7FBFF", "#DFE9F3", "#A5B6C7")
        else -> if (light) listOf("#F2EEE7", "#FFF9F0", "#E9DFD2", "#D9CFC2")
                else listOf("#141310", "#201E19", "#2C2821", "#39342A")
    }.map(::color)
    val bg = surfaces[0]
    val panel = surfaces[1]
    val panel2 = surfaces[2]
    val line = surfaces[3]
    val ink = color(if (light) "#261F18" else "#F6F0E4")
    val muted = color(if (light) "#655C51" else "#C0B8AD")
    val accent = color(when (accentName) {
        "ice" -> if (light) "#235D80" else "#A5D3F1"
        "olive" -> if (light) "#475C22" else "#BFD895"
        "rose" -> if (light) "#8F345D" else "#F1AAC9"
        "lavender" -> if (light) "#644595" else "#CDB4FA"
        "mint" -> if (light) "#196654" else "#91DCC3"
        "gold" -> if (light) "#745200" else "#F3D180"
        else -> if (light) "#A44725" else "#F2A275"
    })
    val onAccent = color(if (light) "#FFF8ED" else "#211B22")
}

internal class Design(private val context: Context, val colors: Palette, serif: String, val motion: Boolean,
                      interfaceFont: String = "geist", private val fontScale: Float = 1f) {
    val manrope = typeface("manrope", true)
    private val regular = typeface(interfaceFont)
    private val bold = typeface(interfaceFont, true)
    private val displayTypeface = typeface(serif)
    val editorial = typeface("fraunces")

    fun typeface(name: String, heavy: Boolean = false): Typeface {
        val base = when (name) {
            "system" -> Typeface.create("sans-serif", Typeface.NORMAL)
            "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "mono" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> {
                val file = when (name) {
                    "instrument", "manrope", "fraunces" -> name
                    else -> "geist"
                }
                fonts.getOrPut(file) { Typeface.createFromAsset(context.assets, "fonts/$file.ttf") }
            }
        }
        return when {
            !heavy -> base
            android.os.Build.VERSION.SDK_INT >= 28 -> Typeface.create(base, 680, false)
            else -> Typeface.create(base, Typeface.BOLD)
        }
    }

    private companion object {
        val fonts = mutableMapOf<String, Typeface>()
    }

    fun text(value: String, size: Int, ink: Int = colors.ink, weight: Boolean = false, headline: Boolean = false) =
        TextView(context).apply {
            text = value
            textSize = size * fontScale
            setTextColor(ink)
            typeface = if (headline) displayTypeface else if (weight) bold else regular
            includeFontPadding = false
        }

    fun tag(value: String, ink: Int = colors.accent) = text(value, 10, ink, true).apply { letterSpacing = .14f }

    fun loading(label: String) = row().apply {
        minimumHeight = context.dp(43)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        addView(SignalWave(context, colors.accent, motion), LinearLayout.LayoutParams(context.dp(24), context.dp(24)))
        addView(gap(10))
        addView(text(label, 14, colors.muted))
    }

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun gap(size: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(size), context.dp(size))
    }

    fun pad(view: View, x: Int, y: Int = x) {
        view.setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))
    }

    fun shape(fill: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = context.dp(radius).toFloat()
        if (stroke != 0) setStroke(context.dp(1), stroke)
    }

    fun tap(view: View, radius: Int, action: () -> Unit) {
        view.foreground = RippleDrawable(ColorStateList.valueOf(colors.accent and 0x00ffffff or 0x27000000),
            null, shape(Color.WHITE, radius))
        view.setOnClickListener { action() }
        view.isFocusable = true
    }

    fun button(label: String, solid: Boolean = false, icon: String? = null, action: () -> Unit): LinearLayout {
        val v = row()
        val ink = if (solid) colors.onAccent else colors.ink
        v.gravity = Gravity.CENTER
        v.background = shape(if (solid) colors.accent else colors.panel2, 23)
        pad(v, 15, 10)
        if (icon != null) {
            v.addView(Glyph(context, icon, ink), LinearLayout.LayoutParams(context.dp(17), context.dp(17)))
            v.addView(gap(7))
        }
        v.addView(text(label, 13, ink, true))
        tap(v, 23, action)
        return v
    }

    fun icon(name: String, description: String, size: Int = 43, ink: Int = colors.ink,
             fill: Int = Color.TRANSPARENT, action: () -> Unit): FrameLayout {
        val host = FrameLayout(context)
        host.layoutParams = LinearLayout.LayoutParams(context.dp(size), context.dp(size))
        host.background = shape(fill, size)
        host.contentDescription = description
        val glyph = Glyph(context, name, ink)
        val inner = context.dp((size * .50f).toInt())
        host.addView(glyph, FrameLayout.LayoutParams(inner, inner, Gravity.CENTER))
        tap(host, size, action)
        return host
    }

    fun art(path: String, radius: Int = 13, onLoaded: ((Bitmap) -> Unit)? = null) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = shape(colors.panel2, radius)
        clipToOutline = true
        setImageDrawable(GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(colors.panel2, colors.panel)))
        Art.load(this, path, onLoaded)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

internal object Art {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val inFlight = mutableMapOf<String, MutableList<(Bitmap) -> Unit>>()
    private val failedUntil = LruCache<String, Long>(160)
    private const val maxBytes = 4_000_000
    private const val diskBudget = 72L * 1024 * 1024

    fun load(view: ImageView, path: String, onLoaded: ((Bitmap) -> Unit)? = null) {
        if (path.isBlank()) return
        view.tag = path
        cache.get(path)?.let { view.setImageBitmap(it); onLoaded?.invoke(it); return }
        if ((failedUntil.get(path) ?: 0) > SystemClock.elapsedRealtime()) return
        val target = java.lang.ref.WeakReference(view)
        val deliver: (Bitmap) -> Unit = { bitmap ->
            target.get()?.takeIf { it.tag == path && (it.isAttachedToWindow || CloudContract.campaignArtwork(path)) }?.let {
                it.setImageBitmap(bitmap)
                onLoaded?.invoke(bitmap)
            }
        }
        inFlight[path]?.let { it.add(deliver); return }
        inFlight[path] = mutableListOf(deliver)
        loadBitmap(view.context.applicationContext, path)
    }

    fun bitmap(app: Context, path: String, deliver: (Bitmap) -> Unit) {
        cache.get(path)?.let { deliver(it); return }
        inFlight[path]?.let { it.add(deliver); return }
        inFlight[path] = mutableListOf(deliver)
        loadBitmap(app, path)
    }

    private fun loadBitmap(app: Context, path: String) {
        Work.image({
            when {
                path.startsWith("https://") -> remote(app, path)
                path.matches(Regex("offline:[a-f0-9]{64}")) -> {
                    val file=app.filesDir.resolve("downloads/${path.removePrefix("offline:")}/cover.jpg")
                    if (file.length() in 1..maxBytes.toLong()) decode(file.readBytes()) else null
                }
                path.startsWith("cover:") -> {
                    val name = path.removePrefix("cover:")
                    if (name.matches(Regex("[a-f0-9]+\\.jpg"))) {
                        val file = java.io.File(app.filesDir, "covers/$name")
                        if (file.length() in 1..6_000_000) decode(file.readBytes()) else null
                    } else null
                }
                else -> app.assets.open(path).use { decode(it.readBytes()) }
            }
        }) { result ->
            val callbacks = inFlight.remove(path).orEmpty()
            val bitmap = result.getOrNull()
            if (bitmap == null) {
                failedUntil.put(path, SystemClock.elapsedRealtime() + 20_000)
                if (CloudContract.campaignArtwork(path)) android.util.Log.w("FerrousCampaign", "Artwork unavailable; will retry on refresh")
            }
            else {
                failedUntil.remove(path)
                cache.put(path, bitmap)
                callbacks.forEach { it(bitmap) }
            }
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val dimension = maxOf(bounds.outWidth, bounds.outHeight)
        if (dimension <= 0) return null
        var sample = 1
        while (dimension / sample > 1000) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun offlineBitmap(context: Context, url: String) = cache.get(url) ?: remote(context,url)

    private fun remote(context: Context, url: String): Bitmap? {
        val key = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val folder = context.cacheDir.resolve("artwork-v1")
        val stored = folder.resolve(key)
        if (stored.isFile) {
            val cached = runCatching { if (stored.length() in 1..maxBytes.toLong()) decode(stored.readBytes()) else null }.getOrNull()
            if (cached != null) {
                stored.setLastModified(System.currentTimeMillis())
                return cached
            }
            stored.delete()
        }
        val campaign = CloudContract.campaignArtwork(url)
        val byteLimit = if (campaign) 12_000_000 else maxBytes
        val connection = (URL(url).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            connectTimeout = 5000
            readTimeout = if (campaign) 15000 else 6000
            if (campaign) instanceFollowRedirects = false
        }
        val bytes = try {
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > byteLimit) return null
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
        val bitmap = decode(bytes) ?: return null
        runCatching {
            folder.mkdirs()
            val atomic = android.util.AtomicFile(stored)
            val stream = atomic.startWrite()
            try {
                stream.write(bytes)
                atomic.finishWrite(stream)
            } catch (error: Exception) {
                atomic.failWrite(stream)
                throw error
            }
            synchronized(this) {
                val files = folder.listFiles().orEmpty().filter { it.name.length == 64 }
                var total = files.sumOf { it.length() }
                for (file in files.sortedBy { it.lastModified() }) {
                    if (total <= diskBudget) break
                    val size = file.length()
                    if (file.delete()) total -= size
                }
            }
        }
        return bitmap
    }
}

internal class SignalWave(context: Context, ink: Int, private val motion: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val phase = if (motion) SystemClock.uptimeMillis() / 140.0 else .5
        val middle = height / 2f
        val bar = width / 13f
        for (index in 0..4) {
            val swing = kotlin.math.sin(phase + index * .92).toFloat()
            val peak = height * (.13f + .22f * ((swing + 1f) / 2f))
            val x = width * (.16f + index * .17f)
            canvas.drawRoundRect(x - bar / 2, middle - peak, x + bar / 2, middle + peak,
                bar / 2, bar / 2, paint)
        }
        if (motion && isShown) postInvalidateOnAnimation()
    }
}

internal class GallerySkeleton(context: Context, palette: Palette, private val motion: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = android.graphics.Matrix()
    private val surface = palette.panel2
    private val highlight = palette.line
    private var shimmer: android.graphics.LinearGradient? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shimmer = if (motion && w > 0) android.graphics.LinearGradient(0f, 0f, w / 2f, 0f,
            intArrayOf(surface, highlight, surface), null, android.graphics.Shader.TileMode.CLAMP) else null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        shimmer?.let {
            val phase = (SystemClock.uptimeMillis() % 1550) / 1550f
            matrix.setTranslate(-width / 2f + width * 1.5f * phase, 0f)
            it.setLocalMatrix(matrix)
        }
        paint.color = surface
        paint.shader = shimmer
        val gap = context.dp(11f)
        val size = (width - 2 * gap) / 3
        val coverHeight = minOf(size, height * .72f)
        val round = context.dp(12f)
        for (index in 0..2) {
            val x = index * (size + gap)
            canvas.drawRoundRect(x, 0f, x + size, coverHeight, round, round, paint)
            canvas.drawRoundRect(x, coverHeight + 11f, x + size * .78f, coverHeight + 22f, 5f, 5f, paint)
            canvas.drawRoundRect(x, coverHeight + 31f, x + size * .54f, coverHeight + 38f, 4f, 4f, paint)
        }
        if (motion && isShown) postInvalidateOnAnimation()
    }
}

internal class Glyph @JvmOverloads constructor(
    context: Context, var name: String = "", var ink: Int = Color.WHITE
) : View(context) {
    private val path = Path()
    private val speakerWave = android.graphics.RectF(9f, 5f, 20f, 19f)
    private val heart = Path().apply {
        moveTo(12f, 20f)
        cubicTo(2f, 14f, 1f, 8f, 5f, 5f)
        cubicTo(8f, 3f, 11f, 4.5f, 12f, 7f)
        cubicTo(13f, 4.5f, 16f, 3f, 19f, 5f)
        cubicTo(23f, 8f, 22f, 14f, 12f, 20f)
        close()
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.65f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        canvas.save()
        canvas.translate((width - 24 * scale) / 2, (height - 24 * scale) / 2)
        canvas.scale(scale, scale)
        paint.color = ink
        paint.style = Paint.Style.STROKE
        fun line(vararg coords: Float) {
            path.rewind()
            path.moveTo(coords[0], coords[1])
            for (i in 2 until coords.size step 2) path.lineTo(coords[i], coords[i + 1])
            canvas.drawPath(path, paint)
        }
        fun circle(x: Float, y: Float, radius: Float) = canvas.drawCircle(x, y, radius, paint)
        fun rounded(x: Float, y: Float, right: Float, bottom: Float, radius: Float) =
            canvas.drawRoundRect(x, y, right, bottom, radius, radius, paint)
        fun triangle(x: Float = 8f, end: Float = 19f) {
            paint.style = Paint.Style.FILL
            line(x, 4f, end, 12f, x, 20f, x, 4f)
            paint.style = Paint.Style.STROKE
        }
        when (name) {
            "download" -> { line(12f, 3f, 12f, 15f); line(7f, 10f, 12f, 15f, 17f, 10f); line(4f, 16f, 4f, 20f, 20f, 20f, 20f, 16f) }
            "saved" -> line(5f, 12f, 10f, 17f, 20f, 7f)

            "trending" -> { line(3f, 17f, 9f, 11f, 13f, 15f, 21f, 6f); line(15f, 6f, 21f, 6f, 21f, 12f) }
            "home" -> line(3f, 10f, 12f, 3f, 21f, 10f, 19f, 10f, 19f, 21f, 14f, 21f, 14f,
                15f, 10f, 15f, 10f, 21f, 5f, 21f, 5f, 10f, 3f, 10f)
            "search" -> { circle(10f, 10f, 5.7f); line(14.3f, 14.3f, 21f, 21f) }
            "discover" -> {
                circle(12f, 12f, 9f)
                line(15.5f, 8.4f, 13.7f, 13.7f, 8.4f, 15.5f, 10.3f, 10.3f, 15.5f, 8.4f)
            }
            "library" -> {
                rounded(4f, 4f, 8f, 20f, 1f); rounded(11f, 4f, 14f, 20f, 1f); line(17f, 5f, 21f, 19f)
            }
            "speaker" -> {
                line(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f, 4f, 9f)
                canvas.drawArc(speakerWave, -49f, 98f, false, paint)
            }
            "share" -> {
                circle(6f, 12f, 2.5f); circle(18f, 6f, 2.5f); circle(18f, 18f, 2.5f)
                line(8.5f, 11f, 15.5f, 7.2f); line(8.5f, 13f, 15.5f, 16.8f)
            }
            "shuffle" -> {
                line(4f, 6f, 8f, 6f, 16f, 18f, 21f, 18f)
                line(18f, 15f, 21f, 18f, 18f, 21f)
                line(4f, 18f, 8f, 18f, 16f, 6f, 21f, 6f)
                line(18f, 3f, 21f, 6f, 18f, 9f)
            }
            "repeat" -> {
                line(4f, 11f, 4f, 7f, 6f, 5f, 20f, 5f); line(17f, 2f, 20f, 5f, 17f, 8f)
                line(20f, 13f, 20f, 17f, 18f, 19f, 4f, 19f); line(7f, 16f, 4f, 19f, 7f, 22f)
            }
            "settings" -> {
                for (i in 0..2) {
                    val y = 6f + i * 6
                    val x = if (i == 1) 15f else 9f
                    line(3f, y, x-2f, y); line(x+2f, y, 21f, y); circle(x,y,2f)
                }
            }
            "play" -> triangle()
            "pause" -> { paint.style = Paint.Style.FILL; rounded(7f, 5f, 10f, 19f, .8f); rounded(14f, 5f, 17f, 19f, .8f) }
            "next" -> { triangle(5f, 16f); line(19f, 5f, 19f, 19f) }
            "previous" -> { canvas.rotate(180f, 12f, 12f); triangle(5f, 16f); line(19f, 5f, 19f, 19f) }
            "heart", "liked" -> {
                if (name == "liked") paint.style = Paint.Style.FILL
                canvas.drawPath(heart,paint)
            }
            "down" -> line(5f, 9f, 12f, 16f, 19f, 9f)
            "back" -> line(15f, 5f, 8f, 12f, 15f, 19f)
            "chevron" -> line(9f, 5f, 16f, 12f, 9f, 19f)
            "plus" -> { line(5f, 12f, 19f, 12f); line(12f, 5f, 12f, 19f) }
            "minus" -> line(5f, 12f, 19f, 12f)
            "music" -> { line(9f, 17f, 9f, 5f, 20f, 3f, 20f, 14f); circle(6.4f, 17f, 2.6f); circle(17.4f, 14f, 2.6f) }
            "queue" -> { line(4f, 6f, 20f, 6f); line(4f, 12f, 20f, 12f); line(4f, 18f, 13f, 18f) }
            "more" -> { paint.style = Paint.Style.FILL; circle(5f, 12f, 1.7f); circle(12f, 12f, 1.7f); circle(19f, 12f, 1.7f) }
            "link" -> { line(6f, 18f, 18f, 6f, 18f, 14f); line(10f, 6f, 18f, 6f) }
            "check" -> line(5f, 12f, 10f, 17f, 20f, 7f)
        }
        canvas.restore()
    }
}
