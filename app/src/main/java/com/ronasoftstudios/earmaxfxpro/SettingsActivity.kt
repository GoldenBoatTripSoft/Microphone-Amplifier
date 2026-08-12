package com.ronasoftstudios.earmaxfxpro

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.ronasoftstudios.earmaxfxpro.databinding.ActivitySettingsBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemSettingRowBinding
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.ui.language.LanguageActivity
import com.vnnami.applib.utils.ads.LibPaywall

/**
 * Settings — the sample routes its SETTINGS button to PremiumHelper's `PHSettingsActivity`.
 *
 * Driven against the real app: red toolbar, then Remove Ads / Customer Support / Share /
 * Privacy Policy / Terms Of Service, closing with the app name and version. The row icons are the
 * sample's own `ph_ic_*` vectors, extracted from its APK.
 *
 * One row is ours and not the sample's: **Language**, second in the list, hosting the wrapper's
 * Compose picker ([com.vnnami.applib.ui.language.LanguageActivity]). The sample ships English-only;
 * this clone ships 29 locales, so it needs a way to switch.
 *
 * **This screen carries no ads — deliberately, and permanently.** Settings / Language / Policy /
 * Feedback are a no-ads zone (docs/AD_PLACEMENTS.md §4): no banner, no native, and no interstitial on
 * the way in or out. Monetising the screen that holds "Remove Ads", the privacy policy and the support
 * link is what gets an app reported.
 *
 * The Remove Ads row still only traces: the ad stack honours premium state, but no paywall is wired
 * until the client's IAP product ids land (§5).
 */
class SettingsActivity : BaseActivity() {

    private lateinit var b: ActivitySettingsBinding

    // The sample's red bar runs all the way up behind the status bar. Padding the content root
    // (the base's default) would leave a black strip above it, so insets are applied to the
    // toolbar itself instead — see onCreate.
    override val padStatusBarContent: Boolean get() = false

    private data class Row(
        val key: String,
        @DrawableRes val icon: Int,
        @StringRes val title: Int,
        @StringRes val subtitle: Int,
        val onClick: () -> Unit
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)

        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { logClick("settings.back"); finish() }

        // Let the red toolbar bleed up behind the status bar (as the sample's does) by growing its
        // top padding by the inset rather than pushing the whole content down.
        ViewCompat.setOnApplyWindowInsetsListener(b.toolbar) { v, insets ->
            v.updatePadding(top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top)
            insets
        }

        rows().forEach { addRow(it) }
    }

    private fun rows() = listOf(
        // The one monetisation-adjacent thing this screen is allowed to do: open the paywall.
        Row("remove_ads", R.drawable.ph_ic_remove_ads, R.string.settings_remove_ads, R.string.settings_remove_ads_sub) {
            if (!LibPaywall.open(this)) Logger.e("IAP_OPEN_FAILED", "screen=$screenName")
        },
        // Language. Not in the sample (it ships English-only), so it is placed BELOW Remove Ads to
        // leave the pixel-verified first-row geometry alone. Opens the wrapper's Compose picker
        // (flag grid + search + Apply), re-skinned to this app's black/red theme; LanguageActivity
        // pushes the choice into AppCompatDelegate.setApplicationLocales on the way out, so the
        // View-based screens behind it come back localized.
        Row("language", R.drawable.ph_ic_language, R.string.settings_language, R.string.settings_language_sub) {
            startActivity(LanguageActivity.newIntent(this))
        },
        // No "Personalized Ads" row: PremiumHelper only adds it where an ad-consent form applies, and
        // the sample does not render it on this device — its list goes straight from Remove Ads to
        // Customer Support. Shipping it unconditionally pushed every row below it down by 234px.
        Row("support", R.drawable.ph_ic_customer_support, R.string.settings_support, R.string.settings_support_sub) {
            email()
        },
        Row("share", R.drawable.ph_ic_share, R.string.settings_share, R.string.settings_share_sub) {
            shareApp()
        },
        // Real links, read out of the sample's ph_privacy_policy_link / ph_terms_link strings.
        Row("privacy", R.drawable.ph_ic_privacy_policy, R.string.settings_privacy, R.string.settings_privacy_sub) {
            open(getString(R.string.ph_privacy_policy_link))
        },
        Row("terms", R.drawable.ph_ic_terms, R.string.settings_terms, R.string.settings_terms_sub) {
            open(getString(R.string.ph_terms_link))
        }
    )

    private fun addRow(r: Row) {
        val v = ItemSettingRowBinding.inflate(LayoutInflater.from(this), b.settingsList, false)
        v.rowIcon.setImageResource(r.icon)
        v.rowTitle.setText(r.title)
        v.rowSubtitle.setText(r.subtitle)
        v.root.onClickLog("settings.${r.key}") { r.onClick() }
        b.settingsList.addView(v.root)

        // Last row is the app identity block: name + "Version: 13.1.1".
        if (r.key == "terms") {
            val ver = ItemSettingRowBinding.inflate(LayoutInflater.from(this), b.settingsList, false)
            ver.rowIcon.setImageResource(R.drawable.ph_app_version)
            ver.rowTitle.setText(R.string.app_name)
            ver.rowSubtitle.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
            ver.root.isClickable = false
            b.settingsList.addView(ver.root)
        }
    }

    private fun open(url: String) =
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Logger.e("OPEN_URL_FAIL", "url=$url", it) }
            .let { }

    private fun shareApp() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://play.google.com/store/apps/details?id=$packageName")
        }
        startActivity(Intent.createChooser(i, getString(R.string.settings_share)))
    }

    private fun email() {
        val i = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:support@ronasoftstudios.com")
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
        }
        runCatching { startActivity(i) }.onFailure { Logger.e("EMAIL_FAIL", null, it) }
    }
}
