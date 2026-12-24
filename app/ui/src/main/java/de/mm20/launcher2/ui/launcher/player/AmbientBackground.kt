package de.mm20.launcher2.ui.launcher.player

import de.mm20.launcher2.ui.glass.GlassStyle
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.glass.blurForScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.pow
import kotlinx.coroutines.delay

/**
 * The colors of the cover, flowing slowly while [isMoving]. Dark enough for white text.
 * @param motion speed of the flow, 1 by default, 0 to stand still
 */
@Composable
internal fun AmbientBackground(albumArt: Bitmap?, isMoving: Boolean, motion: Float = 1f) {
    val sigma = with(LocalDensity.current) { 56.dp.toPx() }
    val colors by produceState<Bitmap?>(null, albumArt) {
        value = albumArt?.let { withContext(Dispatchers.Default) { blurCover(it, sigma) } }
    }
    val moves = isMoving && !GlassStyle.isLight
    val time = remember { mutableFloatStateOf(0f) }
    val speed = remember { FloatArray(1) }
    val currentMotion by rememberUpdatedState(motion)
    LaunchedEffect(moves && motion > 0f) {
        // Animations are turned off in the system settings
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        flow(moves && currentMotion > 0f, speed) { time.floatValue += it * currentMotion }
    }
    Crossfade(colors, animationSpec = tween(900), label = "background") {
        if (it == null) return@Crossfade
        if (Build.VERSION.SDK_INT >= 33) {
            FlowingColors(it, time = { time.floatValue })
        } else {
            Image(
                bitmap = remember(it) { it.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** Slow colors do not need more */
private const val FrameTime = 1f / 32f

/** Calls [advance] with the passed seconds. Starts and stops smoothly. */
private suspend fun flow(isMoving: Boolean, speed: FloatArray, advance: (Float) -> Unit) {
    val target = if (isMoving) 1f else 0f
    var last = withFrameNanos { it }
    while (isMoving || speed[0] > 0.01f) {
        // Waits instead of waking on every refresh of the screen, 90 or 120 times a second
        delay((FrameTime * 1000).toLong())
        val now = withFrameNanos { it }
        val seconds = (now - last) / 1e9f
        last = now
        speed[0] += (target - speed[0]) * (seconds * 2f).coerceAtMost(1f)
        advance(seconds.coerceAtMost(0.1f) * speed[0])
    }
}

private const val FlowShader = """
uniform shader cover;
uniform float2 size;
uniform float2 coverSize;
uniform float time;

half3 layer(float2 p, float angle, float2 shift) {
    float s = sin(angle);
    float c = cos(angle);
    float2 r = float2(p.x * c - p.y * s, p.x * s + p.y * c) + shift;
    return cover.eval((r + 0.5) * coverSize).rgb;
}

half4 main(float2 position) {
    float2 p = (position - 0.5 * size) / size.y;
    // Bends the picture, so that no shape stays recognizable
    p += 0.16 * sin(p.yx * 4.2 + time * float2(0.43, 0.36));
    p += 0.09 * sin(p.yx * 7.4 + time * float2(-0.39, 0.51) + 1.7);
    half3 a = layer(p * 0.85, time * 0.17, 0.12 * sin(time * float2(0.21, 0.26)));
    half3 b = layer(p * 1.15, 2.1 - time * 0.23, 0.16 * cos(time * float2(0.29, 0.19)));
    float mask = 0.5 + 0.5 * sin(p.x * 3.7 + p.y * 2.9 + time * 0.37);
    return half4(mix(a, b, half(smoothstep(0.1, 0.9, mask))), 1.0);
}
"""

/** Size of the layer compared to the screen */
private const val LayerScale = 1f / 8f

/** Calculated in a small layer that is scaled up, because blurred colors have no details. */
@RequiresApi(33)
@Composable
internal fun FlowingColors(colors: Bitmap, time: () -> Float) {
    val shader = remember(colors) {
        RuntimeShader(FlowShader).apply {
            setInputShader(
                "cover",
                BitmapShader(colors, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
                    filterMode = BitmapShader.FILTER_MODE_LINEAR
                },
            )
            setFloatUniform("coverSize", colors.width.toFloat(), colors.height.toFloat())
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val width = (constraints.maxWidth * LayerScale).toInt().coerceAtLeast(1)
                val height = (constraints.maxHeight * LayerScale).toInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeWithLayer(0, 0) {
                        compositingStrategy = CompositingStrategy.Offscreen
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = constraints.maxWidth.toFloat() / width
                        scaleY = constraints.maxHeight.toFloat() / height
                    }
                }
            }
            .drawBehind {
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("time", time())
                drawRect(ShaderBrush(shader))
            }
    )
}

/** White text on this luminance has a contrast of 5 : 1 */
private const val MaxLuminance = 0.16f
private const val Saturation = 1.25f

internal fun blurCover(albumArt: Bitmap, sigma: Float): Bitmap {
    val software = albumArt.copy(Bitmap.Config.ARGB_8888, false) ?: albumArt
    val blurred = blurForScreen(software, sigma)
    val pixels = IntArray(blurred.width * blurred.height)
    blurred.getPixels(pixels, 0, blurred.width, 0, 0, blurred.width, blurred.height)
    for (i in pixels.indices) {
        val gray = pixels[i].let {
            0.3f * android.graphics.Color.red(it) + 0.59f * android.graphics.Color.green(it) +
                    0.11f * android.graphics.Color.blue(it)
        }
        pixels[i] = pixels[i].mapChannels { gray + (it - gray) * Saturation }
    }
    val luminance = pixels.maxOf { android.graphics.Color.luminance(it) }.coerceAtLeast(0.001f)
    val brightness = (MaxLuminance / luminance).pow(1 / 2.4f).coerceAtMost(0.85f)
    for (i in pixels.indices) pixels[i] = pixels[i].mapChannels { it * brightness }
    return Bitmap.createBitmap(pixels, blurred.width, blurred.height, Bitmap.Config.ARGB_8888)
}

private inline fun Int.mapChannels(transform: (Float) -> Float): Int = android.graphics.Color.rgb(
    transform(android.graphics.Color.red(this).toFloat()).toInt().coerceIn(0, 255),
    transform(android.graphics.Color.green(this).toFloat()).toInt().coerceIn(0, 255),
    transform(android.graphics.Color.blue(this).toFloat()).toInt().coerceIn(0, 255),
)
