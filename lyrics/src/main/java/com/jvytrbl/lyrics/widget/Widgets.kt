package com.jvytrbl.lyrics.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.jvytrbl.lyrics.MainActivity
import com.jvytrbl.lyrics.R
import com.jvytrbl.lyrics.music.Music
import com.jvytrbl.lyrics.music.PlaybackState
import com.jvytrbl.lyrics.music.Song
import com.jvytrbl.lyrics.player.PlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Updates the widgets when the song changes, or starts or stops, and at no other time */
internal object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Counts up when a widget was added, stretched, or the phone has started */
    private val asked = MutableStateFlow(0)
    fun refresh() { asked.value++ }

    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        val app = context.applicationContext
        scope.launch {
            combine(Music.song, Music.playbackState, asked) { song, state, ask -> Triple(song, state, ask) }
                .distinctUntilChanged()
                // Players report a new song in several steps
                .debounce(150)
                .collectLatest { (song, state) -> update(app, song, state == PlaybackState.Playing) }
        }
    }

    private suspend fun update(context: Context, song: Song?, isPlaying: Boolean) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = listOf(NormalWidget::class.java, SlimWidget::class.java)
            .flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }
        if (ids.isEmpty()) return
        // Drawn once for all sizes and widgets, and let go when they are sent
        val cover = if (song == null) null else Music.cover(CoverPixels)
        val square = cover?.rounded(0.17f)
        val round = cover?.let { Bitmap.createScaledBitmap(it, SlimPixels, SlimPixels, true).rounded(0.5f) }
        Music.note("widgets ${ids.size}, song ${song != null}, playing $isPlaying, cover ${cover?.width}")
        for (id in ids) {
            val views = if (song == null) rest(context) else responsive(manager.getAppWidgetOptions(id)) { width, height ->
                playing(context, WidgetShape.of(width, height), song, isPlaying, square, round)
            }
            try {
                manager.updateAppWidget(id, views)
            } catch (e: RuntimeException) {
                // Better without its cover than with the last song
                Music.note("widget: ${e.javaClass.simpleName} ${e.message?.take(120)}")
                if (song != null) manager.updateAppWidget(id, playing(context, WidgetShape.of(300, 146), song, isPlaying, null, null))
            }
        }
    }

    private fun responsive(options: Bundle, view: (Int, Int) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            // Its own sizes, upright and turned, and some more for while it is stretched
            @Suppress("DEPRECATION")
            val own = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().take(4)
            val steps = WidgetShape.Steps.map { (w, h) -> SizeF(w.toFloat(), h.toFloat()) }
            return RemoteViews((own + steps).distinct().associateWith { view(it.width.toInt(), it.height.toInt()) })
        }
        fun option(key: String, default: Int) = options.getInt(key, 0).takeIf { it > 0 } ?: default
        val portrait = view(option(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300), option(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110))
        val landscape = view(option(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400), option(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 104))
        return RemoteViews(landscape, portrait)
    }

    internal fun playing(context: Context, shape: WidgetShape, song: Song, isPlaying: Boolean, square: Bitmap?, round: Bitmap?): RemoteViews {
        val views = RemoteViews(
            context.packageName,
            when (shape.kind) {
                WidgetShape.Kind.Mini -> R.layout.widget_mini
                WidgetShape.Kind.Slim -> R.layout.widget_slim
                WidgetShape.Kind.Normal -> R.layout.widget_normal
                WidgetShape.Kind.Tall -> R.layout.widget_tall
            },
        )
        val picture = if (shape.kind == WidgetShape.Kind.Slim) round else square
        if (picture != null) views.setImageViewBitmap(R.id.cover, picture)
        if (shape.cover > 0 && Build.VERSION.SDK_INT >= 31) {
            views.setViewLayoutWidth(R.id.cover, shape.cover.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.cover, shape.cover.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
        if (shape.isTight && Build.VERSION.SDK_INT >= 31) {
            views.setViewLayoutHeight(R.id.gap, shape.gap.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutWidth(R.id.play, 46f, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.play, 46f, TypedValue.COMPLEX_UNIT_DIP)
        }
        if (shape.kind != WidgetShape.Kind.Mini) {
            views.setViewVisibility(R.id.names, if (shape.hasNames) View.VISIBLE else View.INVISIBLE)
            views.setTextViewText(R.id.title, song.title)
            views.setTextViewText(R.id.artist, song.artist)
            views.setViewVisibility(R.id.artist, if (song.artist.isBlank()) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.previous, if (shape.hasPrevious) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.next, if (shape.hasNext) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.previous, WidgetButtons.intent(context, WidgetButtons.Previous))
            views.setOnClickPendingIntent(R.id.next, WidgetButtons.intent(context, WidgetButtons.Next))
        }
        views.setImageViewResource(R.id.play, if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        views.setContentDescription(R.id.play, context.getString(if (isPlaying) R.string.music_widget_pause else R.string.music_widget_play))
        views.setOnClickPendingIntent(R.id.play, WidgetButtons.intent(context, WidgetButtons.Play))
        views.setOnClickPendingIntent(android.R.id.background, open(context, PlayerActivity.intent(context), 1))
        return views
    }

    internal fun rest(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_rest)
        if (!Music.isAllowed(context)) {
            views.setTextViewText(R.id.title, context.getString(R.string.widget_setup))
            views.setTextViewText(R.id.artist, context.getString(R.string.widget_setup_hint))
            views.setOnClickPendingIntent(android.R.id.background, open(context, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 2))
            return views
        }
        val player = Music.playerIntent()
        val name = player?.`package`?.let { appName(context, it) } ?: player?.component?.packageName?.let { appName(context, it) }
        views.setTextViewText(R.id.title, context.getString(R.string.widget_rest))
        views.setTextViewText(R.id.artist, if (name == null) context.getString(R.string.widget_rest_start) else context.getString(R.string.widget_rest_open, name))
        views.setOnClickPendingIntent(android.R.id.background, open(context, player ?: PlayerActivity.intent(context), 3))
        return views
    }

    private fun appName(context: Context, name: String): String? = try {
        context.packageManager.getApplicationInfo(name, 0).loadLabel(context.packageManager).toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        null
    }

    private fun open(context: Context, intent: Intent, code: Int): PendingIntent =
        PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** The largest cover is 180 dp wide. A little softer there, for a third of the memory. */
    private const val CoverPixels = 360
    private const val SlimPixels = 160
}

/** With round corners of [radius], as a part of its width. Widgets cannot cut pictures on all Android versions. */
internal fun Bitmap.rounded(radius: Float): Bitmap {
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(this@rounded, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    Canvas(result).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), width * radius, height * radius, paint)
    return result
}

abstract class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Music.connect()
        Widgets.refresh()
    }

    /** It was stretched, or the phone was turned */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = Widgets.refresh()
}

class NormalWidget : PlayerWidget()
class SlimWidget : PlayerWidget()

/** The buttons of the widgets */
class WidgetButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Music.connect()
        when (intent.action) {
            Play -> Music.togglePause()
            Next -> Music.next()
            Previous -> Music.previous()
        }
    }

    internal companion object {
        const val Play = "play"
        const val Next = "next"
        const val Previous = "previous"

        fun intent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, WidgetButtons::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
