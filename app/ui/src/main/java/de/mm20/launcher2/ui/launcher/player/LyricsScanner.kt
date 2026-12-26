package de.mm20.launcher2.ui.launcher.player

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.Binarizer
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import de.mm20.launcher2.music.LyricsCode
import de.mm20.launcher2.music.ScannedLyrics
import de.mm20.launcher2.music.Track
import de.mm20.launcher2.ui.R
import kotlinx.coroutines.CancellationException
import java.util.concurrent.Executors

/** Reads one QR code after the other from the brightness of camera pictures */
internal class CodeReader {
    private val reader = QRCodeReader()
    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )

    /** @param stride how long a row is in [light], which can be more than [width] */
    fun read(light: ByteArray, stride: Int, width: Int, height: Int): String? {
        val source = PlanarYUVLuminanceSource(light, stride, height, 0, 0, width, height, false)
        // The first is good with uneven light, the second with dark pictures
        return read(HybridBinarizer(source)) ?: read(GlobalHistogramBinarizer(source))
    }

    private fun read(binarizer: Binarizer): String? = try {
        reader.decode(BinaryBitmap(binarizer), hints).text
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }
}

/** What the scanner has found so far. [codes] come from the camera's thread, one after the other. */
internal class LyricsScanState {
    private val codes = LyricsCode()

    /** Which of the parts are here */
    var parts by mutableStateOf(emptyList<Boolean>())
        private set
    var found by mutableStateOf<ScannedLyrics?>(null)
        private set

    /** Something else than lyrics from the studio is in the picture */
    var isOther by mutableStateOf(false)
        private set

    fun add(code: String) {
        if (found != null) return
        if (!code.startsWith("ORBL1:")) {
            isOther = parts.isEmpty()
            return
        }
        isOther = false
        if (!codes.add(code)) return
        parts = List(codes.count) { codes.has(it) }
        found = codes.result
    }
}

private fun hasCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** Takes over lyrics from the codes that Orbl Lyrics Studio shows on a computer */
@Composable
internal fun LyricsScanner(song: Track?, onClose: () -> Unit, onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // For another song, they are only taken over when that is confirmed
    var state by remember { mutableStateOf(LyricsScanState()) }
    var isAllowed by remember { mutableStateOf(hasCamera(context)) }
    var wasAsked by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }
    val currentOnScanned by rememberUpdatedState(onScanned)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        isAllowed = it
        wasAsked = true
    }
    LaunchedEffect(Unit) { if (!isAllowed) ask.launch(Manifest.permission.CAMERA) }
    // It may have been allowed in Android's settings
    LifecycleResumeEffect(Unit) {
        isAllowed = hasCamera(context)
        onPauseOrDispose { }
    }
    val found = state.found
    LaunchedEffect(found) {
        if (found == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (song == null || found.isFor(song)) currentOnScanned(found.text)
    }
    LyricsScannerContent(
        parts = state.parts,
        isOther = state.isOther,
        isDenied = !isAllowed && wasAsked,
        hasFailed = hasFailed,
        otherSong = found?.takeIf { song != null && !it.isFor(song) }?.title,
        song = song?.title.orEmpty(),
        onClose = onClose,
        onSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            )
        },
        onUseAnyway = { found?.let { onScanned(it.text) } },
        onAgain = { state = LyricsScanState() },
    ) {
        if (isAllowed && found == null) CameraCodes(onCode = state::add, onFailed = { hasFailed = true })
    }
}

/** The picture of the camera. Nothing of it is kept: only the codes in it are read. */
@Composable
private fun CameraCodes(onCode: (String) -> Unit, onFailed: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val view = remember {
        PreviewView(context).apply {
            // Can be cut off in the shape of the panel
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val thread = remember { Executors.newSingleThreadExecutor() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    LaunchedEffect(owner) {
        try {
            val camera = ProcessCameraProvider.awaitInstance(context)
            provider = camera
            val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    ).build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            val reader = CodeReader()
            analysis.setAnalyzer(thread) { image ->
                val code = image.use { reader.read(it) }
                if (code != null) view.post { currentOnCode(code) }
            }
            camera.unbindAll()
            camera.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No camera, or another app does not let go of it
            Log.w("MM20", "The camera is not available", e)
            onFailed()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            provider?.unbindAll()
            thread.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun CodeReader.read(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    // The last row can end early
    val light = ByteArray(plane.rowStride * image.height)
    buffer.get(light, 0, minOf(buffer.remaining(), light.size))
    return read(light, plane.rowStride, image.width, image.height)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsScannerContent(
    parts: List<Boolean>,
    isOther: Boolean = false,
    isDenied: Boolean = false,
    hasFailed: Boolean = false,
    /** The title of the song the lyrics were made for, if it is not this one */
    otherSong: String? = null,
    song: String = "",
    onClose: () -> Unit = {},
    onSettings: () -> Unit = {},
    onUseAnyway: () -> Unit = {},
    onAgain: () -> Unit = {},
    camera: @Composable () -> Unit = {},
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF17171B))
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.lyrics_scan_title), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart).padding(end = 60.dp),
                )
                GlassButton(
                    null, onClose, Modifier.align(Alignment.CenterEnd),
                    icon = R.drawable.close_24px, description = stringResource(R.string.player_close),
                )
            }
            if (otherSong == null && !isDenied && !hasFailed) Box(
                Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                camera()
            }
            Text(
                when {
                    otherSong != null -> stringResource(R.string.lyrics_scan_other_song, otherSong, song)
                    hasFailed -> stringResource(R.string.lyrics_scan_failed)
                    isDenied -> stringResource(R.string.lyrics_scan_denied)
                    isOther -> stringResource(R.string.lyrics_scan_other_code)
                    parts.isEmpty() -> stringResource(R.string.lyrics_scan_hint)
                    else -> stringResource(R.string.lyrics_scan_progress, parts.count { it }, parts.size)
                },
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )
            if (parts.size > 1 && otherSong == null) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (isHere in parts) Box(
                    Modifier.size(12.dp).clip(CircleShape).background(Color.White.copy(alpha = if (isHere) 1f else 0.25f))
                )
            }
            if (otherSong != null) {
                GlassButton(stringResource(R.string.lyrics_scan_use_anyway), onUseAnyway, Modifier.fillMaxWidth(), isMain = true)
                GlassButton(stringResource(R.string.lyrics_scan_again), onAgain, Modifier.fillMaxWidth())
            } else if (isDenied) {
                GlassButton(stringResource(R.string.lyrics_scan_settings), onSettings, Modifier.fillMaxWidth(), isMain = true)
            }
        }
    }
}
