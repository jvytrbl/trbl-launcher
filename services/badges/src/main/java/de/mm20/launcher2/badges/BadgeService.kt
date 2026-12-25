package de.mm20.launcher2.badges

import android.content.Context
import android.os.UserHandle
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager
import de.mm20.launcher2.search.Application
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import org.koin.core.component.inject
import de.mm20.launcher2.badges.providers.AppShortcutBadgeProvider
import de.mm20.launcher2.badges.providers.BadgeProvider
import de.mm20.launcher2.badges.providers.CloudBadgeProvider
import de.mm20.launcher2.badges.providers.HiddenItemBadgeProvider
import de.mm20.launcher2.badges.providers.NotificationBadgeProvider
import de.mm20.launcher2.badges.providers.PluginBadgeProvider
import de.mm20.launcher2.badges.providers.SuspendedAppsBadgeProvider
import de.mm20.launcher2.badges.providers.ProfileBadgeProvider
import de.mm20.launcher2.preferences.ui.BadgeSettings
import de.mm20.launcher2.search.Searchable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent

interface BadgeService {
    fun getBadge(searchable: Searchable): Flow<Badge?>
}

internal class BadgeServiceImpl(
    private val context: Context,
    private val settings: BadgeSettings,
) : BadgeService, KoinComponent {

    private val profileManager: ProfileManager by inject()

    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private val badgeProviders = MutableStateFlow<List<BadgeProvider>>(emptyList())

    init {
        scope.launch {
            settings.distinctUntilChanged().collectLatest {
                val providers = mutableListOf<BadgeProvider>()
                providers += ProfileBadgeProvider()
                providers += HiddenItemBadgeProvider()
                if (it.notifications) {
                    providers += NotificationBadgeProvider()
                }
                if (it.cloudFiles) {
                    providers += CloudBadgeProvider(context)
                }
                if (it.shortcuts) {
                    providers += AppShortcutBadgeProvider(context)
                }
                if (it.suspendedApps) {
                    providers += SuspendedAppsBadgeProvider()
                }
                if (it.plugins) {
                    providers += PluginBadgeProvider(context)
                }
                badgeProviders.value = providers
            }
        }
    }

    /** One after the other: with one worker for each item, they only get in each other's way */
    private val lane = Dispatchers.Default.limitedParallelism(1)

    /** What the badges of all apps depend on */
    private class AppBadges(
        val profiles: Map<UserHandle, Profile.Type>,
        val hidden: Set<String>,
        val notifications: Map<String, Badge>,
        val suspendedApps: Boolean,
    ) {
        fun of(app: Application): Badge? = listOfNotNull(
            ProfileBadgeProvider.getBadge(profiles[app.user]),
            if (app.key in hidden) HiddenItemBadgeProvider.HiddenItem else null,
            notifications[app.componentName.packageName],
            if (suspendedApps && app.isSuspended) SuspendedAppsBadgeProvider.Suspended else null,
        ).combine()
    }

    /**
     * Found out once for all apps. Each app used to ask for all of this on its own, and again
     * whenever the launcher came back on screen: hundreds of small jobs at the worst moment.
     */
    private val appBadges = settings.distinctUntilChanged().flatMapLatest { settings ->
        combine(
            profileManager.profiles.map { all -> all.associate { it.userHandle to it.type } }.distinctUntilChanged(),
            HiddenItemBadgeProvider().hiddenItemKeys.map { it.toSet() }.distinctUntilChanged(),
            if (settings.notifications) NotificationBadgeProvider().badges.distinctUntilChanged() else flowOf(emptyMap()),
        ) { profiles, hidden, notifications ->
            AppBadges(profiles, hidden, notifications, settings.suspendedApps)
        }
    }.flowOn(lane).shareIn(scope, SharingStarted.WhileSubscribed(5000), 1)

    override fun getBadge(searchable: Searchable): Flow<Badge?> {
        if (searchable is Application) {
            return appBadges.map { it.of(searchable) }.distinctUntilChanged().flowOn(lane)
        }
        return badgeProviders.flatMapLatest { providers ->
            if (providers.isEmpty()) return@flatMapLatest flowOf(null)
            combine(providers.map { it.getBadge(searchable) }) { it.filterNotNull() }
                .map { it.combine() }
                .flowOn(lane)
        }
    }

}