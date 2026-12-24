package de.mm20.launcher2.ui.glass

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import de.mm20.launcher2.ui.diagnostics.DrawParts
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerStrategy
import androidx.compose.ui.graphics.ColorFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import de.mm20.launcher2.ktx.isAtLeastApiLevel

private const val TintAlpha = 0.14f
/** How much the wallpaper is darkened (or lightened, for a light tint) so that text stays readable */
private const val ShadeAlpha = 0.36f
private const val EdgeLightAlpha = 0.55f
/** Without the shader, bright areas cannot be shaded more than dark ones, so all get more */
private const val FlatShadeAlpha = 0.45f
private val LensWidth = 18.dp
private val LensStrength = 30.dp
private val EdgeWidth = 1.dp

/**
 * Clear glass with a liquid edge: a lightly tinted, blurred piece of [wallpaper] that is bent like a lens
 * near the edges.
 */
fun Modifier.glass(
    wallpaper: GlassWallpaper,
    tint: Color,
    shape: Shape,
    dim: Boolean = false,
    alpha: Float = 1f,
): Modifier = this
    .clip(shape)
    .then(GlassElement(wallpaper, tint, shape, dim, alpha))

private data class GlassElement(
    val wallpaper: GlassWallpaper,
    val tint: Color,
    val shape: Shape,
    val dim: Boolean,
    val alpha: Float,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(wallpaper, tint, shape, dim, alpha)

    override fun update(node: GlassNode) {
        if (node.wallpaper !== wallpaper) node.resetShader()
        node.wallpaper = wallpaper
        node.tint = tint
        node.shape = shape
        node.dim = dim
        node.alpha = alpha
        node.invalidateDraw()
    }
}

private class GlassNode(
    var wallpaper: GlassWallpaper,
    var tint: Color,
    var shape: Shape,
    var dim: Boolean,
    var alpha: Float,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private var origin = Offset.Zero
    private var scale = 1f
    private var rootSize = Size.Zero

    private var lens: LensShader? = null
    private var lensFailed = false

    fun resetShader() {
        lens = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached || coordinates.size.width == 0) return
        val screen = coordinates.findRootCoordinates()
        // In light glass, the wallpaper behind a card moves along with its page, so that the card
        // stays the same picture during a swipe
        val root = if (GlassStyle.isLight) pageOf(coordinates, screen) else screen
        val width = coordinates.size.width.toFloat()
        val newOrigin = root.localPositionOf(coordinates, Offset.Zero)
        val newScale = (root.localPositionOf(coordinates, Offset(width, 0f)).x - newOrigin.x) / width
        val newRootSize = root.size.toSize()
        if (newOrigin != origin && newScale == scale && newRootSize == rootSize && look != null) {
            // A kept picture moves along, and shows what is behind it again when it has come to rest
            resting?.cancel()
            resting = coroutineScope.launch {
                delay(120)
                origin = newOrigin
                invalidateDraw()
            }
            return
        }
        resting?.cancel()
        if (newOrigin != origin || newScale != scale || newRootSize != rootSize) {
            origin = newOrigin
            scale = newScale
            rootSize = newRootSize
            invalidateDraw()
        }
    }

    private fun pageOf(coordinates: LayoutCoordinates, screen: LayoutCoordinates): LayoutCoordinates {
        var at = coordinates.parentLayoutCoordinates
        while (at != null) {
            if (at.size == screen.size) return at
            at = at.parentLayoutCoordinates
        }
        return screen
    }

    /** What a kept picture of light glass depends on */
    private data class Look(
        val size: Size, val origin: Offset, val scale: Float, val rootSize: Size, val tint: Color,
        val shade: Float, val dim: Boolean, val corner: Float, val wallpaper: GlassWallpaper,
    )

    private var picture: GraphicsLayer? = null
    private var look: Look? = null
    private var resting: Job? = null

    override fun onDetach() {
        picture?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        picture = null
        look = null
    }

    /** Light glass, drawn once and then moved as a picture. Large sheets are drawn directly. */
    private fun ContentDrawScope.drawLightGlass(glassTint: Color, cornerRadius: Float) {
        if (size.width * size.height > rootSize.width * rootSize.height * 0.5f || size.minDimension < 1f) {
            return drawFlatGlass(glassTint, cornerRadius)
        }
        val layer = picture ?: requireGraphicsContext().createGraphicsLayer().also {
            it.compositingStrategy = LayerStrategy.Offscreen
            picture = it
        }
        val now = Look(
            size, origin, scale, rootSize, glassTint, GlassStyle.smoked(FlatShadeAlpha), dim, cornerRadius, wallpaper
        )
        if (now != look) {
            look = now
            layer.record { drawFlatGlass(glassTint, cornerRadius) }
        }
        drawLayer(layer)
    }

    override fun ContentDrawScope.draw() {
        if (!rootSize.isEmpty() && scale > 0f && alpha > 0f && !DrawParts.noGlass) {
            val cornerRadius = (shape as? CornerBasedShape)?.topStart?.toPx(size, this) ?: 0f
            val glassTint = GlassStyle.tinted(tint.copy(alpha = TintAlpha))
            // Software canvases throw when they are asked to draw a runtime shader
            val lens = if (!GlassStyle.isLight && drawContext.canvas.nativeCanvas.isHardwareAccelerated) lens() else null
            if (lens != null && isAtLeastApiLevel(33)) {
                lens.update(
                    size = size,
                    cornerRadius = cornerRadius,
                    origin = origin,
                    scale = scale,
                    rootSize = rootSize,
                    tint = glassTint,
                    shade = GlassStyle.smoked(ShadeAlpha),
                    alpha = alpha,
                    dim = if (dim) WallpaperDimAlpha else 0f,
                    lensWidth = LensWidth.toPx(),
                    lensStrength = LensStrength.toPx(),
                    edgeWidth = EdgeWidth.toPx(),
                )
                drawIntoCanvas {
                    it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, lens.paint)
                }
            } else if (GlassStyle.isLight && alpha == 1f && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawLightGlass(glassTint, cornerRadius)
            } else {
                drawFlatGlass(glassTint, cornerRadius)
            }
        }
        drawContent()
    }

    private fun lens(): LensShader? {
        if (!isAtLeastApiLevel(33) || lensFailed) return null
        return lens ?: try {
            LensShader(wallpaper.blurred).also { lens = it }
        } catch (e: IllegalArgumentException) {
            Log.e("Glass", "Glass shader could not be compiled", e)
            lensFailed = true
            null
        }
    }

    /** Blur, tint and edge light without the lens effect, for slow phones and before Android 13 */
    private fun DrawScope.drawFlatGlass(glassTint: Color, cornerRadius: Float) {
        val image = wallpaper.blurred.asImageBitmap()
        val cover = CoverTransform(image.width, image.height, rootSize)
        val smoke = flatSmoke(
            tint = glassTint,
            shade = GlassStyle.smoked(FlatShadeAlpha),
            dark = tint.luminance() < 0.5f,
            dim = if (dim) WallpaperDimAlpha else 0f,
        )
        withTransform({
            scale(1f / scale, 1f / scale, Offset.Zero)
            translate(cover.offset.x - origin.x, cover.offset.y - origin.y)
            scale(cover.scale, cover.scale, Offset.Zero)
        }) {
            // All colours in one go: layers over each other are what slow graphics chips are bad at
            drawImage(image, Offset.Zero, alpha = alpha, colorFilter = ColorFilter.colorMatrix(smoke))
        }
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = EdgeLightAlpha),
                0.5f to Color.White.copy(alpha = EdgeLightAlpha * 0.2f),
                1f to Color.White.copy(alpha = EdgeLightAlpha * 0.6f),
            ),
            cornerRadius = CornerRadius(cornerRadius),
            style = Stroke(EdgeWidth.toPx() * 2f),
            alpha = alpha,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LensShader(private val image: Bitmap) {
    private val shader = RuntimeShader(GlassShaderSource).apply {
        setInputShader(
            "image",
            BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
        )
    }

    val paint = Paint().also { it.shader = shader }

    fun update(
        size: Size,
        cornerRadius: Float,
        origin: Offset,
        scale: Float,
        rootSize: Size,
        tint: Color,
        shade: Float,
        alpha: Float,
        dim: Float,
        lensWidth: Float,
        lensStrength: Float,
        edgeWidth: Float,
    ) {
        val cover = CoverTransform(image.width, image.height, rootSize)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("cornerRadius", cornerRadius)
        shader.setFloatUniform(
            "imageOrigin",
            (origin.x - cover.offset.x) / cover.scale,
            (origin.y - cover.offset.y) / cover.scale,
        )
        shader.setFloatUniform("imageScale", scale / cover.scale)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        shader.setFloatUniform("alpha", alpha)
        shader.setFloatUniform("shade", shade)
        shader.setFloatUniform("dim", dim)
        shader.setFloatUniform("lensWidth", lensWidth)
        shader.setFloatUniform("lensStrength", lensStrength)
        shader.setFloatUniform("edgeWidth", edgeWidth)
        shader.setFloatUniform("edgeLight", EdgeLightAlpha)
    }
}

internal const val GlassShaderSource = """
uniform shader image;
uniform float2 size;
uniform float cornerRadius;
uniform float2 imageOrigin;
uniform float imageScale;
uniform float4 tint;
uniform float alpha;
uniform float shade;
uniform float dim;
uniform float lensWidth;
uniform float lensStrength;
uniform float edgeWidth;
uniform float edgeLight;

float distanceToEdge(float2 p) {
    float2 q = abs(p) - size * 0.5 + cornerRadius;
    return cornerRadius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
}

// The smoke itself, seen at a point of the glass
float3 smoke(float2 at) {
    float3 color = float3(image.eval(imageOrigin + at * imageScale).rgb);
    float luma = dot(color, float3(0.2126, 0.7152, 0.0722));
    color = clamp(mix(float3(luma), color, 1.3), 0.0, 1.0);
    color *= 1.0 - dim;
    // Shade more where the wallpaper is close to the text color, to keep text readable
    float tintLuma = dot(tint.rgb, float3(0.2126, 0.7152, 0.0722));
    float contrast = abs(luma - tintLuma);
    color = mix(color, float3(step(0.5, tintLuma)), shade * (0.55 + 1.3 * contrast));
    return mix(color, tint.rgb, tint.a);
}

half4 main(float2 position) {
    float2 p = position - size * 0.5;
    float d = distanceToEdge(p);
    // Most of the glass is flat: only near the edge it bends and shines
    if (d >= lensWidth && d >= edgeWidth * 1.5) return half4(half3(smoke(position) * alpha), alpha);

    float2 gradient = float2(
        distanceToEdge(p - float2(1.0, 0.0)) - distanceToEdge(p + float2(1.0, 0.0)),
        distanceToEdge(p - float2(0.0, 1.0)) - distanceToEdge(p + float2(0.0, 1.0))
    );
    float2 normal = gradient / max(length(gradient), 0.001);

    float bend = clamp(1.0 - d / lensWidth, 0.0, 1.0);
    bend = bend * bend;
    float3 color = smoke(position - normal * bend * lensStrength);

    float facing = dot(normal, normalize(float2(-0.5, -1.0)));
    float light = 0.25 + 0.75 * max(facing, 0.0) + 0.35 * max(-facing, 0.0);
    float edge = 1.0 - smoothstep(edgeWidth * 0.5, edgeWidth * 1.5, d);
    float glow = bend * bend * 0.12;
    color = mix(color, float3(1.0), (edge * edgeLight + glow) * light);
    return half4(half3(color * alpha), alpha);
}
"""

/** The colours of the smoke as one calculation: livelier, darker by [dim] and [shade], then [tint] over it */
internal fun flatSmoke(tint: Color, shade: Float, dark: Boolean, dim: Float): ColorMatrix {
    val keep = (1f - dim) * (1f - shade) * (1f - tint.alpha)
    val shadeColor = if (dark) 0f else 1f
    val lively = ColorMatrix().apply { setToSaturation(1.3f) }
    fun added(channel: Float) = (shadeColor * shade * (1f - tint.alpha) + channel * tint.alpha) * 255f
    val add = floatArrayOf(added(tint.red), added(tint.green), added(tint.blue))
    for (row in 0..2) {
        for (column in 0..2) lively[row, column] *= keep
        lively[row, 4] = add[row]
    }
    return lively
}
