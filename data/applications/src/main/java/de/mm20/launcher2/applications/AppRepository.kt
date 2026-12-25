package de.mm20.launcher2.applications

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import de.mm20.launcher2.events.PackageInvalidationEvent
import de.mm20.launcher2.events.PackagesInvalidationEvent
import de.mm20.launcher2.events.SystemEventBus
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SearchableRepository
import de.mm20.launcher2.search.StringNormalizer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.merge
import de.mm20.launcher2.events.ShortcutsChangedEvent
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface AppRepository : SearchableRepository<Application> {
    fun findOne(
        packageName: String,
        user: UserHandle,
    ): Flow<Application?>

    fun findMany(): Flow<ImmutableList<Application>>
}

internal class AppRepositoryImpl(
    private val context: Context,
    private val profileManager: ProfileManager,
    private val systemEventBus: SystemEventBus,
    private val stringNormalizer: StringNormalizer,
    private val permissionsManager: PermissionsManager,
) : AppRepository {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val launcherApps =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    private val installedApps = MutableStateFlow<List<LauncherApp>>(emptyList())

    /** null until they were asked for the first time, so that nobody takes them for removed */
    private val webApps = MutableStateFlow<List<WebApp>?>(null)

    private val allApps: Flow<List<Application>> = combine(installedApps, webApps.filterNotNull()) { apps, web ->
        // Never only web apps: the others would be taken for uninstalled
        if (apps.isEmpty()) emptyList() else apps + web
    }

    private val profiles = profileManager.unlockedProfiles

    private val mutex = Mutex()

    init {
        scope.launch {
            systemEventBus.events
                .collect { event ->
                    when (event) {
                        is PackagesInvalidationEvent -> {
                            mutex.withLock {
                                val apps = installedApps.value.toMutableList()
                                for (packageName in event.packageNames) {
                                    apps.removeAll { packageName == it.componentName.packageName && it.user == event.user }
                                    apps.addAll(getApplications(packageName, event.user))
                                }
                                installedApps.value = apps
                            }
                        }

                        is PackageInvalidationEvent -> {
                            mutex.withLock {
                                val apps = installedApps.value.toMutableList()
                                apps.removeAll { event.packageName == it.componentName.packageName && it.user == event.user }
                                apps.addAll(getApplications(event.packageName, event.user))
                                installedApps.value = apps
                            }
                        }

                        else -> {}
                    }
                }
        }

        scope.launch {
            profiles.runningFold<List<Profile>, Pair<List<Profile>?, List<Profile>?>>(null to null) { acc, value ->
                acc.second to value
            }.collectLatest { (prev, curr) ->
                if (curr == null) return@collectLatest
                if (prev == null) {
                    curr.forEach { addProfile(it) }
                } else {
                    val added = curr - prev
                    val removed = prev - curr
                    added.forEach { addProfile(it) }
                    removed.forEach { removeProfile(it) }
                }
            }
        }
    }

    init {
        // Pages that browsers have added
        scope.launch {
            var browsers = findBrowsers()
            merge(
                permissionsManager.hasPermission(PermissionGroup.AppShortcuts).map { null },
                WebApp.changes.map { null },
                systemEventBus.events.filter { it is ShortcutsChangedEvent || it is PackageInvalidationEvent || it is PackagesInvalidationEvent },
            ).collect { event ->
                if (event is ShortcutsChangedEvent) {
                    // Messengers change theirs with every message
                    if (event.packageName !in browsers) return@collect
                } else if (event != null) {
                    browsers = findBrowsers()
                }
                updateWebApps(browsers)
            }
        }
    }

    /** Whatever goes wrong with web apps, the other apps must not wait for them */
    private fun findBrowsers(): Set<String> = try {
        WebApp.getBrowsers(context)
    } catch (e: RuntimeException) {
        Log.w("MM20", "Browsers are not available", e)
        emptySet()
    }

    private fun updateWebApps(browsers: Set<String>) {
        val pinned = try {
            if (!launcherApps.hasShortcutHostPermission()) null
            else WebApp.getPinned(launcherApps)?.filter { WebApp.isWebApp(it, browsers) }?.map { WebApp(context, it) }
        } catch (e: RuntimeException) {
            Log.w("MM20", "Web apps are not available", e)
            null
        }
        WebApp.areKnown = pinned != null
        // Those from before stay when they cannot be asked for now
        if (pinned == null) webApps.compareAndSet(null, emptyList())
        else webApps.value = pinned
    }

    private suspend fun addProfile(profile: Profile) {
        mutex.withLock {
            val apps = installedApps.value.toMutableList()
            apps.addAll(getApplications(null, profile.userHandle))
            installedApps.value = apps
        }
    }

    private fun removeProfile(profile: Profile) {
        scope.launch {
            mutex.withLock {
                val apps = installedApps.value.toMutableList()
                apps.removeAll { it.user == profile.userHandle }
                installedApps.value = apps
            }
        }
    }

    private fun getApplications(packageName: String?, userHandle: UserHandle): List<LauncherApp> {
        if (packageName == context.packageName) return emptyList()

        return try {
            launcherApps.getActivityList(packageName, userHandle)
                .mapNotNull { getApplication(it) }
        } catch (e: SecurityException) {
            emptyList()
        }
    }


    private fun getApplication(
        launcherActivityInfo: LauncherActivityInfo
    ): LauncherApp? {
        if (launcherActivityInfo.applicationInfo.packageName == context.packageName && !context.packageName.endsWith(
                ".debug"
            )
        ) return null
        return LauncherApp(context, launcherActivityInfo)
    }

    override fun findOne(
        packageName: String,
        user: UserHandle,
    ): Flow<Application?> {
        return installedApps.map {
            it.firstOrNull {
                it.componentName.packageName == packageName && it.user == user
            }
        }
    }

    override fun findMany(): Flow<ImmutableList<Application>> {
        return allApps.map { it.toImmutableList() }
    }

    override fun search(query: String, allowNetwork: Boolean): Flow<ImmutableList<Application>> {
        val normalizedQuery = stringNormalizer.normalize(query)

        return allApps.map { apps ->
            withContext(Dispatchers.Default) {
                val normalizerId = stringNormalizer.id
                val appResults = mutableListOf<Application>()
                if (query.isEmpty()) {
                    appResults.addAll(apps)
                } else {
                    appResults.addAll(apps.mapNotNull { app ->
                        val cachedLabel = when (app) {
                            is LauncherApp -> app.cachedNormalizerResult
                            is WebApp -> app.cachedNormalizerResult
                            else -> null
                        }
                        val score = ResultScore.from(
                            query = normalizedQuery,
                            primaryFields = listOf(
                                if (cachedLabel?.first == normalizerId) {
                                    cachedLabel.second
                                } else {
                                    stringNormalizer.normalize(app.label).also {
                                        when (app) {
                                            is LauncherApp -> app.cachedNormalizerResult = normalizerId to it
                                            is WebApp -> app.cachedNormalizerResult = normalizerId to it
                                        }
                                    }
                                }
                            ),
                        )
                        if (score.score < 0.8f) return@mapNotNull null
                        when (app) {
                            is LauncherApp -> app.copy(score = score)
                            is WebApp -> app.copy(score = score)
                            else -> app
                        }
                    })

                    val componentName = ComponentName.unflattenFromString(query)
                    getActivityByComponentName(componentName)?.let { appResults.add(it) }
                }
                appResults.sort()
                appResults.toImmutableList()
            }
        }
    }

    private fun getActivityByComponentName(componentName: ComponentName?): LauncherApp? {
        componentName ?: return null
        val intent = Intent().setComponent(componentName)
        val lai = launcherApps.resolveActivity(intent, Process.myUserHandle())
        return lai?.let {
            LauncherApp(context, lai)
        }
    }
}