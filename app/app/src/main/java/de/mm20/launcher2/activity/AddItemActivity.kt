package de.mm20.launcher2.activity

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import de.mm20.launcher2.R
import de.mm20.launcher2.applications.WebApp
import de.mm20.launcher2.appshortcuts.AppShortcut
import de.mm20.launcher2.services.favorites.FavoritesService
import org.koin.android.ext.android.inject

class AddItemActivity : Activity() {

    private val favoritesService: FavoritesService by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shortcut = AppShortcut(this, intent)
        if (shortcut?.packageName in WebApp.getBrowsers(this)) {
            // It is now an app like the others, and found where new apps are
            Toast.makeText(this, getString(R.string.web_app_added, shortcut?.label), Toast.LENGTH_SHORT).show()
        } else if (shortcut != null) {
            favoritesService.pinItem(shortcut)
        } else {
            Log.w("MM20", "Shortcut could not be added")
        }
        finish()
    }
}
