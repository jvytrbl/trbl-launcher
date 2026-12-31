package com.jvytrbl.lyrics.car

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.SystemClock
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.view.MotionEvent
import android.view.View
import androidx.annotation.RequiresApi
import com.jvytrbl.lyrics.R
import com.jvytrbl.lyrics.music.Lyrics
import com.jvytrbl.lyrics.music.PlaybackClock
import com.jvytrbl.lyrics.player.LyricsState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * Orbl in the car: the lyrics page, or the player with the big cover. A tap on the cover changes
 * between them. All sizes are in [u], a hundredth of the width in the drawings.
 */
@RequiresApi(33)
@SuppressLint("ViewConstructor")
internal class CarView(context: Context, private val buttonsDo: CarButtons) : View(context) {
    var showsLyrics = true
    /** Null while nothing plays */
    var song: CarSong? = null; set(value) { field = value; wake() }
    var lyrics: LyricsState = LyricsState.Loading; set(value) { field = value; wake() }
    var clock: PlaybackClock? = null; set(value) { field = value; wake() }
    var isPlaying = false; set(value) { field = value; keepScreenOn = value; wake() }

    private fun now() = SystemClock.elapsedRealtime()
    /** Draws on for a moment, until everything has come to rest. While music plays it never does. */
    private fun wake() { awakeUntil = now() + 4000; invalidate() }
    private var awakeUntil = 0L

    /** Read from the app's own file. Made from the resource, each would take a copy of the font, 4 MB. */
    private fun face(weight: Int): Typeface = resources.openRawResourceFd(R.font.google_sans_flex).use { file ->
        val font = Font.Builder(file.parcelFileDescriptor, file.startOffset, file.length).setWeight(weight).setFontVariationSettings("'wght' $weight").build()
        Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build()).setSystemFallback("sans-serif").build()
    }
    private val bold = face(720)
    private val normal = face(430)
    private var u = 1f
    private var shown: CarSong? = null
    private val flow = Flow().apply { colors(Nothing.soft, Nothing.soft) }
    private var soft = Nothing.soft; private var softBefore = soft
    private var changedAt = 0L
    private var time = 14f; private var speed = 0f; private var last = 0L
    private var pressed = -1; private var pressedAt = 0L
    private var downY = 0f; private var moved = false; private var dragged = 0f; private var letGo = 0L

    private val small = RenderNode("colours").apply { setUseCompositingLayer(true, Paint(Paint.FILTER_BITMAP_FLAG)) }; private var smallAt = 0L
    /** Cover, name and buttons, which rest most of the time */
    private val side = RenderNode("side").apply { setUseCompositingLayer(true, null) }; private var sideOf: Any? = null
    private val back = Paint(); private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; letterSpacing = -.03f; color = Color.WHITE }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val buttons = Array(4) { RectF() }; private val cover = RectF()

    /** Draws a word bright once it is sung */
    private inner class Word(val row: Row, val index: Int) : CharacterStyle() {
        override fun updateDrawState(p: TextPaint) {
            val lit = row.lit > index
            p.color = Color.argb(((if (lit) 1f else if (row.past) .5f else .34f) * 255).toInt(), 255, 255, 255)
            if (lit) p.setShadowLayer(1.5f * u, 0f, 0f, 0x8CFFFFFF.toInt()) else p.clearShadowLayer()
        }
    }
    private inner class Row(val line: Lyrics.Line, width: Int) {
        var lit = 0; var past = false; var size = .8f; var top = 0f
        // The words as a finished picture, with room for their glow. Only made again when a word lights up.
        private val node = RenderNode("line").apply { setUseCompositingLayer(true, null) }
        private var drawnLit = -1; private var drawnPast = false
        fun draw(c: Canvas, x: Float, y: Float) {
            val room = (3 * u).toInt(); val h = layout.height
            if (drawnLit != lit || drawnPast != past || !node.hasDisplayList()) {
                drawnLit = lit; drawnPast = past
                node.setPosition(0, 0, layout.width + 2 * room, h + 2 * room)
                node.pivotX = room.toFloat(); node.pivotY = room + h / 2f
                val into = node.beginRecording(); into.translate(room.toFloat(), room.toFloat()); layout.draw(into); node.endRecording()
            }
            node.scaleX = size; node.scaleY = size; node.translationX = x - room; node.translationY = y - room
            c.drawRenderNode(node)
        }
        fun letGo() = node.discardDisplayList()
        val count: Int
        val layout: StaticLayout
        init {
            // A pause without words is three dots
            val said = if (line.isInterlude) "\u2022 \u2022 \u2022" else line.text
            val text = SpannableString(said); var at = 0; var n = 0
            if (line.syllables.isNotEmpty()) line.syllables.forEach { s -> val end = min(at + s.text.length, said.length); if (end > at) text.setSpan(Word(this, n), at, end, 0); n++; at = end }
            else said.split(" ").forEach { w -> if (w.isNotEmpty()) text.setSpan(Word(this, n++), at, at + w.length, 0); at += w.length + 1 }
            count = n
            layout = StaticLayout.Builder.obtain(text, 0, text.length, words, width).setMaxLines(6).setLineSpacing(0f, .92f).setIncludePad(false).build()
        }
        fun litAt(pos: Long): Int {
            if (line.syllables.isNotEmpty()) return line.syllables.count { it.start <= pos }
            val long = min(line.end - line.start, if (line.isInterlude) Long.MAX_VALUE else 6000L).coerceAtLeast(1) * if (line.isInterlude) 1f else .74f
            return (1 + ((pos - line.start) / long * count).toInt()).coerceIn(1, count)
        }
    }
    private var rows = emptyList<Row>(); private var rowsOf: Lyrics? = null
    private var scroll = Float.NaN; private var isMoving = false

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        u = min(w / 92.6f, h / 50f); words.textSize = 4.7f * u; rowsOf = null; scroll = Float.NaN
    }

    override fun onDraw(c: Canvas) {
        val now = now()
        val dt = if (last == 0L) 0f else min(.1f, (now - last) / 1000f); last = now
        val track = song ?: Nothing
        if (track !== shown) {
            shown = track
            if (track.soft !== soft) { softBefore = soft; soft = track.soft; flow.colors(softBefore, soft); changedAt = now }
        }
        speed += ((if (isPlaying && showsLyrics) 1f else 0f) - speed) * min(1f, dt * 3); time += dt * speed
        val k = min(1f, (now - changedAt) / 900f)
        // Soft colours need no sharp picture: a small one, made larger, and a new one only 20 times a second
        if (!small.hasDisplayList() || k < 1f && now - smallAt >= 32 || speed > .01f && now - smallAt >= 48) {
            smallAt = now
            val w = width / Coarse + 2; val h = height / Coarse + 2
            back.shader = flow.at(w.toFloat(), h.toFloat(), time, k)
            small.setPosition(0, 0, w, h)
            small.beginRecording().drawRect(0f, 0f, w.toFloat(), h.toFloat(), back); small.endRecording()
        }
        c.save(); c.scale(Coarse.toFloat(), Coarse.toFloat()); c.translate(-1f, -1f); c.drawRenderNode(small); c.restore()
        if (showsLyrics) drawLyrics(c, track, dt, now) else drawPlayer(c, track)
        closeButton(c)
        if (!isAttachedToWindow || !isPlaying && now >= awakeUntil) return
        // Quick while something moves, and calm while only the colours flow: each picture is sent to the car
        if (isMoving || k < 1f || now < awakeUntil - 3000) postInvalidateOnAnimation() else postInvalidateDelayed(33)
    }

    private fun drawLyrics(c: Canvas, track: CarSong, dt: Float, now: Long) {
        val side = 27 * u; val left = 4 * u; val right = width - 3.4f * u - side
        val room = (right - left - 3 * u).toInt()
        val found = (lyrics as? LyricsState.Found)?.lyrics.takeIf { track !== Nothing }
        if (rowsOf !== found || found == null && rows.isNotEmpty()) {
            rowsOf = found; scroll = Float.NaN; dragged = 0f; var y = 0f
            rows = found?.lines.orEmpty().map { l -> Row(l, room).also { it.top = y; y += it.layout.height + 2.7f * u } }
        }
        val pos = position(track); val isSynced = found?.isSynced == true
        val at = found?.lineAt(pos) ?: -1
        c.saveLayer(0f, 0f, right - u, height.toFloat(), null)
        if (rows.isEmpty()) {
            label.typeface = bold; label.textSize = 3.6f * u
            val say = when { track === Nothing -> R.string.car_start_music; lyrics is LyricsState.Loading -> R.string.car_looking; else -> R.string.car_no_lyrics }
            text(c, context.getString(say), left, height / 2f, 3.2f * u, bold, 255, room.toFloat())
        } else {
            val aim = rows[at.coerceAtLeast(0)].let { it.top + it.layout.height / 2f }
            isMoving = scroll.isNaN() || abs(aim - scroll) > .5f || dragged != 0f && isSynced
            scroll = if (scroll.isNaN()) aim else scroll + (aim - scroll) * (1 - exp(-dt * 6.5f))
            // What the finger scrolled comes back a moment after it is let go
            if (isSynced && letGo > 0 && now - letGo > 2500) { dragged *= exp(-dt * 5); if (abs(dragged) < .5f) dragged = 0f }
            rows.forEachIndexed { i, r ->
                val on = i == at
                r.size += ((if (on) 1f else .8f) - r.size) * min(1f, dt * 7); r.past = i < at || !isSynced
                // A second voice sings along with the line before it
                r.lit = if (on || isSynced && r.line.isBackground && pos in r.line.start..r.line.end) r.litAt(pos) else 0
                val y = top(r)
                if (y + r.layout.height < 0 || y > height) { r.letGo(); return@forEachIndexed }
                r.draw(c, left, y)
            }
        }
        // Clear of the button in the corner above, and of the one that Android Auto has below
        fill.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(0, -1, -1, 0), floatArrayOf(.12f, .3f, .7f, .95f), Shader.TileMode.CLAMP)
        fill.blendMode = BlendMode.DST_IN; c.drawRect(0f, 0f, right, height.toFloat(), fill); fill.blendMode = null; fill.shader = null
        c.restore()

        val state = listOf<Any>(track, isPlaying, pressed, now - pressedAt < 120, width, height)
        if (this.side.hasDisplayList() && sideOf == state) { c.drawRenderNode(this.side); return }
        sideOf = state
        this.side.setPosition((right - 4 * u).toInt(), 0, width, height)
        val into = this.side.beginRecording(); into.translate(-(right - 4 * u).toInt().toFloat(), 0f); drawSide(into, track, right, side); this.side.endRecording()
        c.drawRenderNode(this.side)
    }
    private fun drawSide(c: Canvas, track: CarSong, right: Float, side: Float) {
        val high = side + 15.2f * u; val y = (height - high) / 2
        cover.set(right, y, right + side, y + side); drawCover(c, track, 2f * u)
        text(c, track.title.ifEmpty { context.getString(R.string.widget_rest) }, right, y + side + 4.1f * u, 2.5f * u, bold, 255, side)
        text(c, track.artist, right, y + side + 6.6f * u, 1.75f * u, normal, 190, side)
        val cy = y + side + 12f * u
        button(c, 0, right + 2.8f * u, cy, 2.8f * u, false); button(c, 1, right + 10.4f * u, cy, 3.4f * u, true); button(c, 2, right + 18f * u, cy, 2.8f * u, false)
    }
    private fun top(r: Row) = height * .44f + r.top - scroll + dragged

    private fun drawPlayer(c: Canvas, track: CarSong) {
        fill.shader = LinearGradient(0f, 0f, width.toFloat(), height * .2f, 0x0A08080A, 0x5C08080A, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill); fill.shader = null
        val wide = min(width.toFloat(), 104 * u); val x0 = (width - wide) / 2 + 5.6f * u; val s = 35 * u; val y = (height - s) / 2
        cover.set(x0, y, x0 + s, y + s); drawCover(c, track, 2.8f * u)
        val x = x0 + s + 5.6f * u; val w = (width + wide) / 2 - 6 * u - x
        label.typeface = bold; label.textSize = 6.2f * u; label.letterSpacing = -.04f; label.alpha = 255
        val title = StaticLayout.Builder.obtain(track.title, 0, track.title.length, label, w.toInt()).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setLineSpacing(0f, .88f).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
        c.save(); c.translate(x, y - .4f * u); title.draw(c); c.restore()
        text(c, track.artist, x, y + title.height + 3.4f * u, 3f * u, normal, 208, w)
        val cy = y + s - 4.9f * u; val by = cy - 9.7f * u; val pos = position(track); val part = if (track.duration > 0) pos.toFloat() / track.duration else 0f
        fill.color = 0x38FFFFFF; c.drawRoundRect(x, by, x + w, by + .7f * u, u, u, fill)
        fill.color = Color.WHITE; c.drawRoundRect(x, by, x + w * part.coerceIn(0f, 1f), by + .7f * u, u, u, fill)
        fun mm(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        text(c, mm(pos), x, by + 3f * u, 1.8f * u, normal, 184, w)
        label.textSize = 1.8f * u; text(c, mm(track.duration), x + w - label.measureText(mm(track.duration)), by + 3f * u, 1.8f * u, normal, 184, w)
        val m = x + w / 2; button(c, 0, m - 11.9f * u, cy, 3.8f * u, false); button(c, 1, m, cy, 4.9f * u, false); button(c, 2, m + 11.9f * u, cy, 3.8f * u, false)
    }

    private fun drawCover(c: Canvas, track: CarSong, r: Float) {
        shadow.color = 0xFF000000.toInt(); shadow.alpha = 90; shadow.maskFilter = BlurMaskFilter(2.6f * u, BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(cover.left + u, cover.top + 2.4f * u, cover.right - u, cover.bottom + 1.8f * u, r, r, shadow)
        val b = track.art
        if (b == null) { fill.color = 0xFF2A2A30.toInt(); c.drawRoundRect(cover, r, r, fill) } else {
            val s = maxOf(cover.width() / b.width, cover.height() / b.height)
            art.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate(cover.centerX() - b.width * s / 2, cover.centerY() - b.height * s / 2) }) }
            c.drawRoundRect(cover, r, r, art)
        }
        edge.shader = null; edge.color = 0x38FFFFFF; edge.strokeWidth = .13f * u; c.drawRoundRect(cover, r, r, edge)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, face: Typeface, alpha: Int, room: Float) {
        label.typeface = face; label.textSize = size; label.letterSpacing = -.015f; label.alpha = alpha
        c.drawText(TextUtils.ellipsize(s, label, room, TextUtils.TruncateAt.END).toString(), x, y, label)
    }

    private fun button(c: Canvas, i: Int, x: Float, y: Float, r0: Float, white: Boolean) {
        val r = r0 * if (pressed == i || now() - pressedAt < 120 && pressed == -1 - i - 1) .93f else 1f
        buttons[i].set(x - r0 - 1.2f * u, y - r0 - 1.2f * u, x + r0 + 1.2f * u, y + r0 + 1.2f * u)
        val strong = if (i == 1) 1.8f else 1f
        if (white) { fill.shader = null; fill.color = Color.WHITE } else fill.shader = LinearGradient(x, y - r, x + r * .4f, y + r, intArrayOf(glass(.2f * strong), glass(.06f * strong), glass(.1f * strong)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill); fill.shader = null
        if (!white) { edge.strokeWidth = .15f * u; edge.shader = LinearGradient(x, y - r, x, y + r, glass(.5f), glass(.2f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r - .07f * u, edge); edge.shader = null }
        fill.color = if (white) 0xFF111111.toInt() else Color.WHITE
        val g = r * .37f
        if (i == 1 && isPlaying) { for (d in floatArrayOf(-.92f, .28f)) c.drawRoundRect(x + d * g, y - g, x + (d + .64f) * g, y + g, .14f * g, .14f * g, fill); return }
        val p = Path()
        if (i == 1) { p.moveTo(x - g * .62f, y - g); p.lineTo(x + g, y); p.lineTo(x - g * .62f, y + g) } else {
            val d = if (i == 2) 1f else -1f
            p.moveTo(x - d * g * .85f, y - g * .88f); p.lineTo(x + d * g * .45f, y); p.lineTo(x - d * g * .85f, y + g * .88f)
            val e = x + d * g * .72f; c.drawRect(e - g * .17f, y - g * .88f, e + g * .17f, y + g * .88f, fill)
        }
        p.close(); c.drawPath(p, fill)
    }
    private fun glass(a: Float) = Color.argb((a.coerceAtMost(1f) * 255).toInt(), 255, 255, 255)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = e.y; moved = false; pressed = buttons.indexOfFirst { it.contains(e.x, e.y) } }
            MotionEvent.ACTION_MOVE -> if (moved || abs(e.y - downY) > 2.4f * u) {
                if (!moved) { moved = true; pressed = -1; downY = e.y }
                if (showsLyrics) { dragged += e.y - downY; letGo = 0 }; downY = e.y
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; letGo = now() }
            MotionEvent.ACTION_UP -> {
                val b = pressed; pressed = -1; letGo = now()
                if (!moved) tap(e.x, e.y, b)
            }
        }
        wake(); return true
    }
    private fun tap(x: Float, y: Float, button: Int) {
        val row = if (showsLyrics && x < cover.left - u) rows.firstOrNull { val t = top(it); y in t - 1.3f * u..t + it.layout.height + 1.3f * u } else null
        when {
            button == 0 -> buttonsDo.previous()
            button == 1 -> buttonsDo.toggle()
            button == 2 -> buttonsDo.next()
            button == 3 -> buttonsDo.close()
            cover.contains(x, y) -> showsLyrics = !showsLyrics
            row != null && rowsOf?.isSynced == true -> { dragged = 0f; buttonsDo.seek(row.line.start + 10) }
        }
    }

    private fun position(track: CarSong): Long = (clock?.currentPosition(now()) ?: 0).coerceIn(0, if (track.duration > 0) track.duration else Long.MAX_VALUE)

    /** In the corner across from the one that Android Auto uses itself */
    private fun closeButton(c: Canvas) {
        val r = 2.2f * u; val x = 5.4f * u; val y = 5.4f * u
        buttons[3].set(0f, 0f, x + r + 3.4f * u, y + r + 3.4f * u)
        fill.shader = null; fill.color = 0x4D000000; c.drawCircle(x, y, r, fill)
        fill.color = glass(if (pressed == 3) .3f else .16f); c.drawCircle(x, y, r, fill)
        // Its alpha would count for everything that is painted with a shader later
        fill.color = Color.WHITE
        edge.shader = null; edge.color = Color.WHITE; edge.strokeWidth = .34f * u; edge.strokeCap = Paint.Cap.ROUND; val g = r * .34f
        c.drawLine(x - g, y - g, x + g, y + g, edge); c.drawLine(x - g, y + g, x + g, y - g, edge)
    }

    private companion object { const val Coarse = 8
        val Nothing = CarSong("", "", null, 0, softColors(null)) }
}

/** [soft] takes a moment to make: not on the main thread */
internal class CarSong(val title: String, val artist: String, val art: Bitmap?, val duration: Long, val soft: Bitmap)

internal interface CarButtons {
    fun previous(); fun toggle(); fun next(); fun seek(to: Long); fun close()
}
