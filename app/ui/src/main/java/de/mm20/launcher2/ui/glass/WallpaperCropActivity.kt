package de.mm20.launcher2.ui.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Lets the user move and zoom the picture in the intent's data, and sets it as wallpaper. */
class WallpaperCropActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: return finish()
        setContent {
            LauncherTheme {
                WallpaperCropScreen(uri, onClose = { finish() })
            }
        }
    }
}

/** Position of an image that always covers the whole [viewport]. */
internal class CropState(private val imageSize: Size) {
    var viewport by mutableStateOf(Size.Zero)
        private set
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    private val minScale
        get() = max(viewport.width / imageSize.width, viewport.height / imageSize.height)

    fun setViewportSize(size: Size) {
        if (size == viewport || size.isEmpty()) return
        viewport = size
        scale = minScale
        offset = Offset(
            (size.width - imageSize.width * scale) / 2f,
            (size.height - imageSize.height * scale) / 2f,
        )
    }

    fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        if (viewport.isEmpty()) return
        val newScale = (scale * zoom).coerceIn(minScale, minScale * MAX_ZOOM)
        // Keep the point between the fingers in place
        val newOffset = centroid - (centroid - offset) * (newScale / scale) + pan
        scale = newScale
        offset = Offset(
            newOffset.x.coerceIn(minOf(viewport.width - imageSize.width * newScale, 0f), 0f),
            newOffset.y.coerceIn(minOf(viewport.height - imageSize.height * newScale, 0f), 0f),
        )
    }

    fun crop(image: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(
            viewport.width.roundToInt(), viewport.height.roundToInt(), Bitmap.Config.ARGB_8888
        )
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(offset.x, offset.y)
        }
        Canvas(result).apply {
            drawColor(android.graphics.Color.BLACK)
            drawBitmap(image, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return result
    }

    private companion object {
        const val MAX_ZOOM = 5f
    }
}

@Composable
private fun WallpaperCropScreen(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun showError() {
        Toast.makeText(context, R.string.wallpaper_crop_error, Toast.LENGTH_LONG).show()
    }

    LaunchedEffect(uri) {
        image = GlassWallpaperStore.decode(context, uri)
        if (image == null) {
            showError()
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val bitmap = image
        if (bitmap == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@Box
        }
        val state = remember(bitmap) {
            CropState(Size(bitmap.width.toFloat(), bitmap.height.toFloat()))
        }
        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { state.setViewportSize(it.toSize()) }
                .pointerInput(state, saving) {
                    if (saving) return@pointerInput
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        state.transform(centroid, pan, zoom)
                    }
                }
                .drawBehind {
                    withTransform({
                        translate(state.offset.x, state.offset.y)
                        scale(state.scale, state.scale, Offset.Zero)
                    }) {
                        drawImage(
                            imageBitmap,
                            dstSize = IntSize(bitmap.width, bitmap.height),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                }
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.wallpaper_crop_hint),
                color = Color.White,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onClose, enabled = !saving) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val cropped = withContext(Dispatchers.Default) { state.crop(bitmap) }
                            if (GlassWallpaperStore.set(context, cropped)) {
                                onClose()
                            } else {
                                showError()
                                saving = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.wallpaper_crop_set))
                }
            }
        }
    }
}
