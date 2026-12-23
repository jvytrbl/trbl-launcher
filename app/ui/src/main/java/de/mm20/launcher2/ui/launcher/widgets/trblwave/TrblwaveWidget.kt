package de.mm20.launcher2.ui.launcher.widgets.trblwave

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.homepages.glassModifier
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

/** @param ownCard whether it stands on the wallpaper and brings its own glass */
@Composable
internal fun TrblwaveWidget(ownCard: Boolean) {
    val context = LocalContext.current
    val repository = koinInject<NotificationRepository>()
    val permissions = koinInject<PermissionsManager>()
    val flow = remember(context, repository) { trblwaveState(context, repository) }
    val state by flow.collectAsStateWithLifecycle(null)
    val access by remember(permissions) { permissions.hasPermission(PermissionGroup.Notifications) }
        .collectAsStateWithLifecycle(true)

    // Shows a tap at once. trblwave answers with a new notification, usually within half a second.
    var expected by remember(state) { mutableStateOf<TrblwaveSound?>(null) }
    LaunchedEffect(expected) {
        if (expected != null) {
            delay(3000)
            expected = null
        }
    }
    val current = state
    val sound = expected ?: current?.sound
    TrblwaveCard(
        sound = sound,
        hasAccess = access,
        ownCard = ownCard,
        onOpen = {
            if (access) context.openTrblwave()
            else context.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        },
        onToggle = {
            if (sound != null && current?.toggle?.trySend() == true) {
                expected = sound.copy(on = !sound.on, paused = false, canPause = false)
            } else {
                context.openTrblwave()
            }
        },
        onNormal = {
            if (sound != null && current?.normal?.trySend() == true) expected = sound.copy(paused = !sound.paused)
        },
    )
}

private fun PendingIntent.trySend(): Boolean = try {
    send()
    true
} catch (_: PendingIntent.CanceledException) {
    false
}

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun Context.openTrblwave() {
    packageManager.getLaunchIntentForPackage(TrblwavePackage)?.let { open(it) }
}

/** [sound] is null while trblwave shows no notification */
@Composable
internal fun TrblwaveCard(
    sound: TrblwaveSound?,
    hasAccess: Boolean,
    ownCard: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNormal: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // On page 1 there is no limit to the height
        val height = if (constraints.hasBoundedHeight) maxHeight else 84.dp
        val narrow = maxWidth < 260.dp
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .then(if (ownCard) glassModifier(shape) else Modifier.clip(shape))
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (ownCard) Color.White else LocalContentColor.current
            ) {
                val buttons = @Composable {
                    if (hasAccess) {
                        if (sound?.canPause == true) Pill(
                            text = stringResource(R.string.trblwave_normal),
                            filled = sound.paused,
                            description = stringResource(if (sound.paused) R.string.trblwave_back else R.string.trblwave_normal),
                            onClick = onNormal,
                        )
                        Pill(
                            text = stringResource(
                                when {
                                    sound == null -> R.string.trblwave_open
                                    sound.on -> R.string.trblwave_on
                                    else -> R.string.trblwave_off
                                }
                            ),
                            filled = sound?.on == true,
                            description = when {
                                sound == null -> stringResource(R.string.trblwave_open)
                                sound.on -> stringResource(R.string.trblwave_turn_off)
                                else -> stringResource(R.string.trblwave_turn_on)
                            },
                            onClick = onToggle,
                        )
                    }
                }
                if (narrow) Column(
                    Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    Texts(sound, hasAccess, icon = false, Modifier.fillMaxWidth(), onOpen)
                    Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
                } else Row(
                    Modifier.fillMaxSize().padding(start = 10.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Texts(sound, hasAccess, icon = true, Modifier.weight(1f), onOpen)
                    buttons()
                }
            }
        }
    }
}

@Composable
private fun Texts(sound: TrblwaveSound?, hasAccess: Boolean, icon: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val name = stringResource(R.string.widget_name_trblwave)
    val title = when {
        !hasAccess || sound == null -> name
        sound.paused -> stringResource(R.string.trblwave_normal)
        else -> sound.sound ?: name
    }
    val details = when {
        !hasAccess -> stringResource(R.string.trblwave_no_access)
        sound == null -> stringResource(R.string.trblwave_not_running)
        !sound.on -> stringResource(R.string.trblwave_is_off)
        sound.paused -> sound.sound?.let { stringResource(R.string.trblwave_paused, it) } ?: name
        else -> listOfNotNull(sound.device, sound.boost?.let { stringResource(R.string.trblwave_boost, it) })
            .joinToString(" · ").ifEmpty { name }
    }
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = if (icon) 8.dp else 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon) Wave(active = hasAccess && sound?.on == true && !sound.paused)
        Column {
            Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                details, fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = LocalContentColor.current.copy(alpha = 0.7f),
            )
        }
    }
}

/** A sound wave; flat while trblwave changes nothing */
@Composable
private fun Wave(active: Boolean) {
    val color = LocalContentColor.current.copy(alpha = if (active) 1f else 0.5f)
    Canvas(Modifier.size(26.dp)) {
        val middle = size.height / 2
        val swing = if (active) size.height * 0.42f else 0f
        val step = size.width / 4
        val path = Path().apply {
            moveTo(0f, middle)
            for (i in 0 until 4) {
                val y = if (i % 2 == 0) middle - swing else middle + swing
                quadraticTo(step * (i + 0.5f), y, step * (i + 1), middle)
            }
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun Pill(text: String, filled: Boolean, description: String, onClick: () -> Unit) {
    val content = LocalContentColor.current
    val fill by animateColorAsState(if (filled) content else content.copy(alpha = 0.1f), label = "pill")
    val label = if (!filled) content else if (content.red + content.green + content.blue > 1.5f) Color(0xFF111114) else Color.White
    Box(
        Modifier
            .height(38.dp)
            .widthIn(min = 54.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, content.copy(alpha = 0.3f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = label, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
internal fun ConfigureTrblwaveWidget() {
    val context = LocalContext.current
    Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.trblwave_info), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { context.openTrblwave() }) { Text(stringResource(R.string.trblwave_open)) }
    }
}
