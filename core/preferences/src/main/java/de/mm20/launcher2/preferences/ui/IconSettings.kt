package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** How apps look everywhere in the launcher */
enum class IconLook {
    /** The apps' own colours */
    Original,

    /** One-colour icons in the colours of the theme */
    Themed,

    /** White symbols on dark, smoky circles */
    Smoke,
}

data class IconSettingsData(
    val look: IconLook,
    val themedIcons: Boolean,
    val forceThemed: Boolean,
    val adaptify: Boolean,
    val iconPack: String?,
)

class IconSettings internal constructor(
    private val launcherDataStore: LauncherDataStore,
) : Flow<IconSettingsData> by (
        launcherDataStore.data.map {
            IconSettingsData(
                look = when {
                    it.iconsSmoke -> IconLook.Smoke
                    it.iconsThemed -> IconLook.Themed
                    else -> IconLook.Original
                },
                themedIcons = it.iconsThemed,
                forceThemed = it.iconsForceThemed,
                adaptify = it.iconsAdaptify,
                iconPack = it.iconsPack,
            )
        }
        ) {

    fun setAdaptifyLegacyIcons(adaptify: Boolean) {
        launcherDataStore.update {
            it.copy(iconsAdaptify = adaptify)
        }
    }

    fun setLook(look: IconLook) {
        launcherDataStore.update {
            it.copy(iconsSmoke = look == IconLook.Smoke, iconsThemed = look == IconLook.Themed)
        }
    }

    /** Leaves the theme's colours as they are, unlike [setLook] */
    fun turnOffSmoke() {
        launcherDataStore.update { it.copy(iconsSmoke = false) }
    }

    fun setForceThemedIcons(forceThemed: Boolean) {
        launcherDataStore.update {
            it.copy(iconsForceThemed = forceThemed)
        }
    }

    fun setIconPack(iconPack: String?) {
        launcherDataStore.update {
            it.copy(iconsPack = iconPack)
        }
    }

    fun setIconPackThemed(iconPackThemed: Boolean) {
        launcherDataStore.update {
            it.copy(iconsPackThemed = iconPackThemed)
        }
    }


}