package com.jvytrbl.lyrics.car

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import kotlin.math.pow

/** The cover without any detail, dark enough for white text: what Orbl's colours flow from */
internal fun softColors(art: Bitmap?): Bitmap {
    val n = 64
    val src = art?.let { Bitmap.createScaledBitmap(it, n, n, true).copy(Bitmap.Config.ARGB_8888, true) }
        ?: Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3A3A44.toInt()) }
    val px = IntArray(n * n).also { src.getPixels(it, 0, n, 0, 0, n, n) }
    var c = Array(3) { k -> FloatArray(n * n) { (px[it] shr (16 - 8 * k) and 255).toFloat() } }
    fun mirror(i: Int): Int { val m = ((i % (2 * n)) + 2 * n) % (2 * n); return if (m < n) m else 2 * n - 1 - m }
    // Three times a box is close to a Gaussian blur
    repeat(3) {
        for (dir in 0..1) c = Array(3) { k -> FloatArray(n * n) { i ->
            var s = 0f; for (d in -8..8) s += if (dir == 0) c[k][i / n * n + mirror(i % n + d)] else c[k][mirror(i / n + d) * n + i % n]; s / 17
        } }
    }
    for (i in 0 until n * n) { val y = .3f * c[0][i] + .59f * c[1][i] + .11f * c[2][i]; for (k in 0..2) c[k][i] = (y + (c[k][i] - y) * 1.25f).coerceIn(0f, 255f) }
    val brightest = (0 until n * n).maxOf { Color.luminance(Color.rgb(c[0][it].toInt(), c[1][it].toInt(), c[2][it].toInt())) }.coerceAtLeast(.001f)
    val dim = (.17f / brightest).pow(1 / 2.4f).coerceAtMost(.85f)
    for (i in 0 until n * n) px[i] = Color.rgb((c[0][i] * dim).toInt(), (c[1][i] * dim).toInt(), (c[2][i] * dim).toInt())
    return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
}

/** The colours of two covers, flowing, and going over from the first to the second */
@RequiresApi(33)
internal class Flow {
    private val shader = RuntimeShader("""
uniform shader A; uniform shader B; uniform float2 size; uniform float time; uniform float k;
float3 mixed(float2 r) { float2 q = (r + 0.5) * 64.0; return mix(A.eval(q).rgb, B.eval(q).rgb, k); }
float3 layer(float2 p, float g, float2 h) { float s = sin(g); float o = cos(g); return mixed(float2(p.x*o - p.y*s, p.x*s + p.y*o) + h); }
half4 main(float2 position) {
    float2 p = (position - 0.5 * size) / size.y;
    p += 0.16 * sin(p.yx * 4.2 + time * float2(0.43, 0.36));
    p += 0.09 * sin(p.yx * 7.4 + time * float2(-0.39, 0.51) + 1.7);
    float3 a = layer(p * 0.85, time * 0.17, 0.12 * sin(time * float2(0.21, 0.26)));
    float3 b = layer(p * 1.15, 2.1 - time * 0.23, 0.16 * cos(time * float2(0.29, 0.19)));
    float m = 0.5 + 0.5 * sin(p.x * 3.7 + p.y * 2.9 + time * 0.37);
    return half4(half3(mix(a, b, smoothstep(0.1, 0.9, m))), 1.0);
}""")
    private fun of(b: Bitmap) = BitmapShader(b, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    fun colors(from: Bitmap, to: Bitmap) { shader.setInputShader("A", of(from)); shader.setInputShader("B", of(to)) }
    fun at(width: Float, height: Float, time: Float, k: Float): Shader = shader.apply { setFloatUniform("size", width, height); setFloatUniform("time", time); setFloatUniform("k", k) }
}

/** One still moment of the flowing colours, with the cover on top like glass */
internal fun glassCover(art: Bitmap?): Bitmap {
    val n = 480; val s = n.toFloat(); val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(out)
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // The blurred cover itself: shaders like the one in Flow need a hardware canvas
    val soft = softColors(art)
    p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.5f, 1.5f, 1.5f, 1f) })
    c.drawBitmap(soft, Rect(6, 6, 58, 58), RectF(0f, 0f, s, s), p); p.colorFilter = null
    val a = RectF(s * .09f, s * .09f, s * .91f, s * .91f); val r = s * .07f
    p.color = 0x70000000; p.maskFilter = BlurMaskFilter(s * .03f, BlurMaskFilter.Blur.NORMAL); c.drawRoundRect(a.left, a.top + s * .02f, a.right, a.bottom + s * .02f, r, r, p); p.maskFilter = null; p.color = -1
    if (art != null) {
        val k = maxOf(a.width() / art.width, a.height() / art.height)
        p.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(a.centerX() - art.width * k / 2, a.centerY() - art.height * k / 2) }) }
        c.drawRoundRect(a, r, r, p); p.shader = null
    }
    p.style = Paint.Style.STROKE; p.strokeWidth = s * .005f; p.color = 0x55FFFFFF; c.drawRoundRect(a, r, r, p)
    return out
}
