package com.vnnami.applib.ui.language

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.compose.rememberNavController
import com.vnnami.applib.locale.LocaleProvider
import com.vnnami.applib.utils.Logger
import dagger.hilt.android.AndroidEntryPoint

/**
 * Plain-Intent host for the Compose [LanguageScreen] so View-based apps can open the wrapper's
 * original language picker (flag grid + search + Apply) — `startActivity(LanguageActivity.newIntent(context))`.
 *
 * No-flicker apply: the screen is wrapped in [LocaleProvider], which observes [LocaleManager] and
 * re-renders the Compose tree IN PLACE when a language is applied (no Activity recreate → no blink).
 * The chosen language is only pushed into the AndroidX per-app locale
 * ([AppCompatDelegate.setApplicationLocales]) when the user LEAVES (in [finish]), so the View-based
 * screens behind it re-localize — but this screen never recreates itself.
 */
@AndroidEntryPoint
class LanguageActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logger.d("SCREEN_CREATE: Change Language")
        // Draw under the system bars so the screen's red TopAppBar extends up behind the status bar
        // (Scaffold/TopAppBar re-add the inset as padding). Icons forced light: the bar is brand red.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        setContent {
            LocaleProvider(this) {
                LanguageScreen(
                    navController = rememberNavController(),
                    onNavigateBack = { finish() },
                    // In-place re-render via LocaleProvider/LocaleManager — nothing to do here.
                    onLanguageApplied = { }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // M8: dedicated VN_NAMI screen-show line for the Change-Language screen.
        Logger.d("screen shown: Change Language")
    }

    /** Apply the chosen per-app locale on the way out (covers both the toolbar back and system back),
     *  so the View-based screens re-localize without ever recreating THIS screen. */
    override fun finish() {
        applyAppLocale()
        super.finish()
    }

    private fun applyAppLocale() {
        val tag = getSharedPreferences("language_prefs", Context.MODE_PRIVATE)
            .getString("language_tag", "").orEmpty()
        if (tag.isEmpty()) return
        // wrapper id → BCP-47 tag matching the app's values-XX folders ("en-rUS"→"en-US", "in"→"id").
        val bcp47 = if (tag == "in") "id" else tag.replace("-r", "-")
        val current = AppCompatDelegate.getApplicationLocales()
        val next = LocaleListCompat.forLanguageTags(bcp47)
        if (current != next) AppCompatDelegate.setApplicationLocales(next)
    }

    companion object {
        @JvmStatic
        fun newIntent(context: Context): Intent = Intent(context, LanguageActivity::class.java)
    }
}
