package de.mm20.launcher2.ui.glass

import androidx.compose.runtime.mutableStateOf
import android.os.PowerManager
import android.os.Build
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit

/** How the glass looks, set by the user. Read while drawing, so that a change shows at once. */
object GlassStyle {
    private const val PREFS = "glass"
    const val DefaultSmoke = 50
    const val DefaultBlur = 9
    const val DefaultTint = 0
    const val DefaultHue = 220

    /** 0 is clear glass, 100 nearly black */
    var smoke by mutableIntStateOf(DefaultSmoke)
        private set

    /** In dp */
    var blur by mutableIntStateOf(DefaultBlur)
        private set

    /** How strong the colour is, in percent */
    var tint by mutableIntStateOf(DefaultTint)
        private set

    /** The colour, 0 to 360 */
    var hue by mutableIntStateOf(DefaultHue)
        private set

    /**
     * Without the bending at the edges and the moving colours behind the lyrics, for phones whose
     * graphics chip is too slow for them. Turned on by itself on those, until the user decides.
     */
    var isLight by mutableStateOf(false)
        private set

    /** Whether [isLight] was turned on by itself */
    var isLightAutomatic by mutableStateOf(false)
        private set
    private var userDecided = false
    private var context: Context? = null
    private var speed = GlassSpeed()

    /** How long the graphics chip typically takes for a frame, in ms, or null if not known yet */
    val graphicsMillis get() = speed.medianNanos.takeIf { it > 0 }?.let { it / 1e6f }

    fun setLight(context: Context, light: Boolean) {
        load(context)
        isLight = light
        isLightAutomatic = false
        userDecided = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("light", light)
            putBoolean("light_automatic", false)
            putBoolean("light_decided", true)
        }
    }

    /** Called for each frame, on a thread of its own, with the time the graphics chip took for it */
    @Synchronized
    fun onFrame(graphicsNanos: Long) {
        val context = context ?: return
        // Older Android versions have the simple glass anyway
        if (Build.VERSION.SDK_INT < 33 || !speed.add(graphicsNanos) || userDecided || isLight) return
        val power = context.getSystemService(PowerManager::class.java)
        if (power != null && (power.isPowerSaveMode || power.currentThermalStatus > PowerManager.THERMAL_STATUS_NONE)) {
            speed.startOver()
            return
        }
        isLight = true
        isLightAutomatic = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("light", true)
            putBoolean("light_automatic", true)
        }
    }

    val isDefault get() = smoke == DefaultSmoke && blur == DefaultBlur && tint == DefaultTint

    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        this.context = context.applicationContext
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        smoke = saved.getInt("smoke", DefaultSmoke).coerceIn(0, 100)
        blur = saved.getInt("blur", DefaultBlur).coerceIn(2, 30)
        tint = saved.getInt("tint", DefaultTint).coerceIn(0, 60)
        hue = saved.getInt("hue", DefaultHue).coerceIn(0, 360)
        isLight = saved.getBoolean("light", false)
        isLightAutomatic = saved.getBoolean("light_automatic", false)
        userDecided = saved.getBoolean("light_decided", false)
    }

    fun set(context: Context, smoke: Int = this.smoke, blur: Int = this.blur, tint: Int = this.tint, hue: Int = this.hue) {
        this.smoke = smoke
        this.blur = blur
        this.tint = tint
        this.hue = hue
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("smoke", smoke)
            putInt("blur", blur)
            putInt("tint", tint)
            putInt("hue", hue)
        }
    }

    /** Dark enough for white text on it */
    val color get() = Color.hsv(hue.toFloat().coerceIn(0f, 359.9f), 0.7f, 0.5f)

    /** What a value that is right at the default smoke becomes with the user's */
    internal fun smoked(value: Float) = (value * smoke / DefaultSmoke).coerceIn(0f, 0.92f)

    /** [base] with the user's colour over it, as one colour with one alpha */
    internal fun tinted(base: Color): Color {
        val strength = tint / 100f
        if (strength <= 0f) return base
        val alpha = 1f - (1f - base.alpha) * (1f - strength)
        val over = color
        fun mix(a: Float, b: Float) = (a * base.alpha * (1f - strength) + b * strength) / alpha
        return Color(mix(base.red, over.red), mix(base.green, over.green), mix(base.blue, over.blue), alpha)
    }
}
