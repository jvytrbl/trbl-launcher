package de.mm20.launcher2.ui.launcher.welcome

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.glass.GlassWallpaperStore
import de.mm20.launcher2.ui.glass.WallpaperCropActivity
import org.koin.compose.koinInject

/** Whether to show the guide: once, and not to somebody who had the launcher already */
internal object WelcomeState {
    private const val PREFS = "welcome"
    private const val KEY = "done"

    fun isNeeded(context: Context): Boolean {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY, false)) return false
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (info.firstInstallTime == info.lastUpdateTime) return true
        finish(context)
        return false
    }

    fun finish(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY, true) }
}

internal enum class WelcomeStep { Tips, Home, Wallpaper, Music }

@Composable
internal fun WelcomeGuide() {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(WelcomeState.isNeeded(context)) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var isHome by remember { mutableStateOf(false) }
    if (shown) LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isHome = isHomeApp(context) }

    AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
        val permissions = koinInject<PermissionsManager>()
        val music by remember(permissions) { permissions.hasPermission(PermissionGroup.Notifications) }
            .collectAsStateWithLifecycle(false)
        val picture by GlassWallpaperStore.hasPicture.collectAsStateWithLifecycle()
        val askForHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isHome = isHomeApp(context)
        }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) context.startActivity(Intent(context, WallpaperCropActivity::class.java).setData(uri))
        }
        val steps = WelcomeStep.entries
        BackHandler { if (step > 0) step-- }
        WelcomeScreen(
            step = steps[step],
            isDone = when (steps[step]) {
                WelcomeStep.Tips -> false
                WelcomeStep.Home -> isHome
                WelcomeStep.Wallpaper -> picture
                WelcomeStep.Music -> music
            },
            onAction = {
                try {
                    when (steps[step]) {
                        WelcomeStep.Tips -> {}
                        WelcomeStep.Home -> askForHome.launch(homeIntent(context))
                        WelcomeStep.Wallpaper -> pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        WelcomeStep.Music -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                } catch (_: ActivityNotFoundException) {
                }
            },
            onAppInfo = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
            },
            onNext = {
                if (step < steps.lastIndex) step++
                else {
                    WelcomeState.finish(context)
                    shown = false
                }
            },
        )
    }
}

private fun isHomeApp(context: Context): Boolean {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == context.packageName
}

private fun homeIntent(context: Context): Intent {
    val roles = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java) else null
    return if (Build.VERSION.SDK_INT >= 29 && roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true) {
        roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
    } else Intent(Settings.ACTION_HOME_SETTINGS)
}

@Composable
internal fun WelcomeScreen(
    step: WelcomeStep,
    isDone: Boolean,
    onAction: () -> Unit,
    onAppInfo: () -> Unit,
    onNext: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF26272D), Color(0xFF0B0B0D), Color(0xFF08080A))))
            // Keeps touches from the home pages behind it
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedContent(
            step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.fillMaxSize().padding(bottom = 104.dp),
            label = "step",
        ) { current ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (current) {
                    WelcomeStep.Tips -> Tips()
                    WelcomeStep.Home -> Ask(R.drawable.home_24px, R.string.welcome_home_title, R.string.welcome_home_info, R.string.welcome_home_action, R.string.welcome_home_done, isDone, onAction)
                    WelcomeStep.Wallpaper -> Ask(R.drawable.wallpaper_24px, R.string.welcome_wallpaper_title, R.string.welcome_wallpaper_info, R.string.welcome_wallpaper_action, R.string.welcome_wallpaper_done, isDone, onAction)
                    WelcomeStep.Music -> {
                        Ask(R.drawable.music_note_24px, R.string.welcome_music_title, R.string.welcome_music_info, R.string.welcome_music_action, R.string.welcome_music_done, isDone, onAction)
                        // Android's protection for apps that do not come from a store
                        if (!isDone && Build.VERSION.SDK_INT >= 33) {
                            Text(
                                stringResource(R.string.welcome_music_blocked), color = Quiet, fontSize = 13.5.sp, lineHeight = 19.sp,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp).widthIn(max = 340.dp),
                            )
                            Text(
                                stringResource(R.string.welcome_app_info), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(CircleShape).clickable(onClick = onAppInfo).padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }
        val steps = WelcomeStep.entries
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                steps.forEach {
                    Box(
                        Modifier
                            .size(if (it == step) 22.dp else 7.dp, 7.dp)
                            .background(Color.White.copy(alpha = if (it == step) 1f else 0.35f), CircleShape)
                    )
                }
            }
            val last = step == steps.last()
            Button(
                stringResource(
                    when {
                        last -> R.string.welcome_start
                        step == WelcomeStep.Tips || isDone -> R.string.welcome_next
                        else -> R.string.welcome_later
                    }
                ),
                filled = last || isDone || step == WelcomeStep.Tips,
                onClick = onNext,
            )
        }
    }
}

private val Quiet = Color(0xFFB8B8C2)

@Composable
private fun Tips() {
    val small = LocalConfiguration.current.screenHeightDp < 640
    Image(painterResource(R.drawable.ic_launcher_orbit), null, Modifier.size(if (small) 104.dp else 188.dp))
    Text(stringResource(R.string.welcome_title), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(if (small) 16.dp else 30.dp))
    Column(Modifier.widthIn(max = 380.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (small) 12.dp else 20.dp)) {
        Tip(R.drawable.swipe_up_alt_24px, R.string.welcome_swipe_up, R.string.welcome_swipe_up_info)
        Tip(R.drawable.swipe_left_alt_24px, R.string.welcome_swipe_side, R.string.welcome_swipe_side_info)
        Tip(R.drawable.adjust_24px, R.string.welcome_hold, R.string.welcome_hold_info)
    }
}

@Composable
private fun Tip(icon: Int, title: Int, info: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Badge(icon, 46)
        Column(Modifier.padding(start = 16.dp)) {
            Text(stringResource(title), color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(info), color = Quiet, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun Badge(icon: Int, size: Int) {
    Box(
        Modifier
            .size(size.dp)
            .background(Color.White.copy(alpha = 0.07f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size((size * 0.5f).dp), tint = Color.White)
    }
}

@Composable
private fun Ask(icon: Int, title: Int, info: Int, action: Int, done: Int, isDone: Boolean, onAction: () -> Unit) {
    Badge(icon, 92)
    Spacer(Modifier.height(26.dp))
    Text(stringResource(title), color = Color.White, fontSize = 27.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(
        stringResource(info), color = Quiet, fontSize = 15.5.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 12.dp, bottom = 28.dp).widthIn(max = 360.dp),
    )
    if (isDone) Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.check_24px_sharp), null, Modifier.size(22.dp), tint = Color(0xFF9BE7B0))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(done), color = Color(0xFF9BE7B0), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    } else Button(stringResource(action), filled = true, onClick = onAction)
}

@Composable
private fun Button(text: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (filled) Color.White else Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (filled) Color(0xFF111114) else Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
    }
}
