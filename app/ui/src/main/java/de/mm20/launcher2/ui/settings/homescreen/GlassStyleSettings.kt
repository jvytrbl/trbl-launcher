package de.mm20.launcher2.ui.settings.homescreen

import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.SliderPreference
import de.mm20.launcher2.ui.glass.GlassStyle
import de.mm20.launcher2.ui.glass.GlassWallpaper
import de.mm20.launcher2.ui.glass.GlassWallpaperLayer
import de.mm20.launcher2.ui.glass.GlassWallpaperStore
import de.mm20.launcher2.ui.glass.glass
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** The look of the glass, with a piece of it to see the change on */
@Composable
internal fun GlassStyleSettings(wallpaper: GlassWallpaper) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        GlassStyle.load(context)
        // Not for every step of the slider: it takes a moment
        snapshotFlow { GlassStyle.blur }.drop(1).collectLatest {
            delay(120)
            GlassWallpaperStore.updateBlur(context)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        GlassPreview(wallpaper)
        // Older Android versions only have this one
        if (Build.VERSION.SDK_INT >= 33) SwitchPreference(
            title = stringResource(R.string.preference_glass_light),
            summary = stringResource(
                if (GlassStyle.isLightAutomatic) R.string.preference_glass_light_automatic
                else R.string.preference_glass_light_summary
            ),
            value = GlassStyle.isLight,
            onValueChanged = { GlassStyle.setLight(context, it) },
        )
        SliderPreference(
            title = stringResource(R.string.preference_glass_smoke),
            value = GlassStyle.smoke, min = 0, max = 100, step = 5, live = true,
            onValueChanged = { GlassStyle.set(context, smoke = it) },
        )
        SliderPreference(
            title = stringResource(R.string.preference_glass_blur),
            value = GlassStyle.blur, min = 2, max = 30, step = 1, live = true,
            onValueChanged = { GlassStyle.set(context, blur = it) },
        )
        SliderPreference(
            title = stringResource(R.string.preference_glass_tint),
            value = GlassStyle.tint, min = 0, max = 60, step = 5, live = true,
            onValueChanged = { GlassStyle.set(context, tint = it) },
        )
        AnimatedVisibility(GlassStyle.tint > 0) {
            SliderPreference(
                title = stringResource(R.string.preference_glass_hue),
                value = GlassStyle.hue, min = 0, max = 360, step = 10, live = true,
                onValueChanged = { GlassStyle.set(context, hue = it) },
                label = { Box(Modifier.size(24.dp).background(GlassStyle.color, CircleShape)) },
            )
        }
        AnimatedVisibility(!GlassStyle.isDefault) {
            Preference(
                title = stringResource(R.string.preference_glass_reset),
                onClick = { GlassStyle.set(context, GlassStyle.DefaultSmoke, GlassStyle.DefaultBlur, GlassStyle.DefaultTint, GlassStyle.DefaultHue) },
            )
        }
    }
}

@Composable
internal fun GlassPreview(wallpaper: GlassWallpaper) {
    // The part of the wallpaper that is at this place of the screen, as the glass shows that part too
    var place by remember { mutableStateOf(IntOffset.Zero) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .onGloballyPositioned {
                val root = it.findRootCoordinates()
                screen = root.size
                place = root.localPositionOf(it, Offset.Zero).round()
            }
    ) {
        GlassWallpaperLayer(
            wallpaper,
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(screen.width, screen.height))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-place.x, -place.y) }
            },
        )
        Row(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .height(92.dp)
                .glass(wallpaper, Color(0xFF111114), RoundedCornerShape(26.dp))
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(stringResource(R.string.preference_glass_preview), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.preference_glass_preview_summary), color = Color.White.copy(alpha = 0.75f), fontSize = 13.5.sp)
            }
        }
    }
}
