package com.vnnami.applib.ui

import android.app.Activity
import android.content.res.Configuration
import com.brian.base_application.BaseApplication
import com.google.firebase.FirebaseApp
import com.nlbn.ads.util.Admob
import com.nlbn.ads.util.AppFlyer
import com.vnnami.applib.BuildConfig
import com.vnnami.applib.R
import com.vnnami.applib.utils.ads.AdsScript
import com.vnnami.applib.utils.ads.PremiumProvider
import com.vnnami.applib.utils.ads.RemoteConfigProvider

/**
 * Intermediate Base Application class to handle library-level configurations.
 * Can be used across multiple apps to share core ad/iap/utility logic.
 */
abstract class BaseLibApplication : BaseApplication() {

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun getListTestDeviceId(): List<String> {
        return emptyList()
    }

    override fun getResumeAdId(): String {
        return AdsScript.OPEN_DEV.takeIf { it.isNotBlank() }?.trim()
            ?: RemoteConfigProvider.get().getAdsConfigValue(AdsScript.OPEN_SPLASH)?.trim() ?: ""
    }

    override fun isForceShowFullAdsTest(): Boolean {
        return true
    }

    override fun isPurchased(): Boolean {
        return PremiumProvider.isPremium(applicationContext)
    }


    override fun onCreate() {
        super.onCreate()
        if(BuildConfig.DEBUG)
            Admob.getInstance()
                .setIntervalShowInterstitial(8)
    }

    override fun enableAdsResume(): Boolean {
        return !PremiumProvider.isPremium(applicationContext)
    }

    override fun getKeyRemoteIntervalShowInterstitial(): String {
        return AdsScript.INTER_DEV.takeIf { it.isNotBlank() }?.trim()
            ?: RemoteConfigProvider.get().getAdsConfigValue(AdsScript.INTER_SPLASH)?.trim() ?: ""
    }

    public override fun initAppFlyerId() {
        AppFlyer.getInstance()
            .initAppFlyer(this, getString(R.string.app_flyer_id), true, false, true) // thay
    }

    override fun iapPremiumKey(): String {
        return defaultIapPremiumKey()
    }

    override fun iapPremiumWeeklyKey(): String {
        return defaultIapPremiumWeeklyKey()
    }

    override fun iapPremiumMonthlyKey(): String {
        return defaultIapPremiumMonthlyKey()
    }

    override fun iapPremiumYearlyKey(): String {
        return defaultIapPremiumYearlyKey()
    }

    override fun iapPublicKey(): String {
        return getString(R.string.public_license_key)
    }

    override fun notifyLanguageSaved(languageCode: String) {
        val appLocale = androidx.core.os.LocaleListCompat.forLanguageTags(languageCode)
        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(appLocale)
    }

    // App-identity resources: declared abstract so each host app supplies its OWN
    // app_name / launcher icon from its own module (R) — avoids defining them twice
    // (here in the wrapper AND in the app). With nonTransitiveRClass, the wrapper's R
    // would otherwise resolve to the wrapper's bundled "Kiss AI" name/icon.
    public abstract override fun getAppNameRes(): Int
    public abstract override fun getIconSplashRes(): Int
    public override fun getSplashLoadingRes(): Int = R.raw.splash_loading
    public override fun getNotificationImages() = intArrayOf(
        R.drawable.icon_noti_1,
        R.drawable.icon_noti_2,
        R.drawable.icon_noti_3,
        R.drawable.icon_noti_4,
        R.drawable.icon_noti_5
    )

    public override fun getNotificationIconRes() = getIconSplashRes()
    public override fun getNotificationChannelPrefix() = "Microphone_Amplifier"
    public override fun getNewFileNotiContentRes() = R.string.new_file_content_notification
    public override fun getScreenshotNotiTitleRes() = R.string.notification_description_11
    public override fun getRecentDocumentsTitleRes() = R.string.your_recent_documents
    public override fun getOpenTextRes() = R.string.open
    public override fun getScanDocumentRes() = R.string.clean_files
    public override fun getWidgetButtonBackgroundRes() = R.drawable.btn_background_primary
    public override fun getDailyCallOpenAppContentRes() = R.string.daily_call_open_app_content
    public override fun getCheckNowTextRes() = R.string.check_now
    public override fun getDocumentPreviewRes() = R.drawable.img_document_preview
    public override fun getFullScreenNoti1Res() = R.string.full_screen_noti
    public override fun getFullScreenNoti2Res() = R.string.full_screen_noti2
    public override fun getNotificationTitles2ArrayRes() = R.array.notification_title2
    public override fun getNotificationMessages2ArrayRes() = R.array.notification_message2
    public override fun getNotificationButtons2ArrayRes() = R.array.notification_button2

    // The 5 bullets on the AAR paywall (base_iap FullScreenActivity) that
    // [com.vnnami.applib.utils.ads.LibPaywall.open] launches — Mic Amplifier's own set: recordings /
    // equalizer / boost+noise / support / no-ads.
    //
    // Two traps, both learned the hard way on device:
    //  - that paywall's background is WHITE, so an icon vector filled white renders as a missing icon
    //    (the whole ic_goprem_feat_* set is #31EDB7 for that reason);
    //  - the inherited ic_goprem_feat_music / _support / _alarm vectors are named after the previous
    //    (alarm-clock) app's features and actually draw CLOCK glyphs, so they cannot be reused by name.
    public override fun getFeature1TextRes(): Int = R.string.feature1_text
    public override fun getFeature1IconRes() = R.drawable.ic_goprem_feat_mic
    public override fun getFeature2TextRes(): Int = R.string.feature2_text
    public override fun getFeature2IconRes() = R.drawable.ic_goprem_feat_equalizer
    public override fun getFeature3TextRes(): Int = R.string.feature3_text
    public override fun getFeature3IconRes() = R.drawable.ic_goprem_feat_speed
    public override fun getFeature4TextRes(): Int = R.string.feature4_text
    public override fun getFeature4IconRes() = R.drawable.ic_goprem_feat_headset
    public override fun getFeature5TextRes(): Int = R.string.feature5_text
    public override fun getFeature5IconRes() = R.drawable.ic_goprem_feat_adfree
    override fun getHomeActivity(): Class<out Activity> {
        return idHomeActivity()
    }

    public override fun getNotiTitleRes() = R.string.noti_title
    public override fun getNotiContentRes() = R.string.noti_content
    public override fun getNotificationOutAppTitleRes() = R.string.you_have_unfinished_file
    public override fun getNotificationOutAppContentRes() = R.string.click_to_see_more
    public override fun setupKoin() {

    }

    override fun hasForegroundServicePermission(): Boolean {
        return true
    }
    abstract fun idHomeActivity(): Class<out Activity>
}
