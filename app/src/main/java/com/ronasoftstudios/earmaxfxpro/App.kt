package com.ronasoftstudios.earmaxfxpro

import android.app.Activity
import android.os.Bundle
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.ui.BaseLibApplication
import dagger.hilt.android.HiltAndroidApp

/**
 * Hilt graph root **and** ads/IAP root.
 *
 * Extends the scaffold's [BaseLibApplication] (→ `base-application` AAR `BaseApplication`), which is
 * what actually boots the ad stack:
 *  - loads `assets/default_ads_config.json` into `FirebaseRemoteConfigUtil` — every `AdsScript` key
 *    resolves through that instance, so **nothing** in the ads layer works without this base class;
 *  - initialises AdMob (nlbn wrapper) + billing, and registers the process-lifecycle observer that
 *    serves the app-open/resume ad (unit from `getResumeAdId()` → `AdsScript.OPEN_SPLASH`);
 *  - reports premium state from [com.vnnami.applib.utils.ads.PremiumProvider], which is how every
 *    banner/native/interstitial call site auto-hides for paying users.
 *
 * Two client-supplied files are prerequisites (see docs/AD_PLACEMENTS.md §5): a `google-services.json`
 * whose `package_name` matches this app's applicationId, and the real `admob_app_id`. The AAR calls
 * Firebase (AppCheck / Messaging / Firestore / RemoteConfig) unguarded during `onCreate`, so a missing
 * or mismatched Firebase config surfaces as a startup crash rather than a degraded ad funnel.
 *
 * App-wide behaviour required by the brief (unchanged):
 *  - **PORTRAIT only, no auto-rotation** — every activity declares `screenOrientation="portrait"`.
 *  - **System NAVIGATION bar hidden on every screen** — [hideNavBarEverywhere]. Bottom banners still
 *    pad themselves by the navigation-bar inset, for the transient swipe-up case.
 */
@HiltAndroidApp
class App : BaseLibApplication() {

    override fun onCreate() {
        super.onCreate()
        Logger.d("APP_CREATE", "app=${getString(R.string.app_name)}")
        Prefs.init(this)
        hideNavBarEverywhere()
    }

    // ── App identity the AAR asks each host app to supply from its OWN module ──
    override fun getAppNameRes(): Int = R.string.app_name
    override fun getIconSplashRes(): Int = R.mipmap.ic_mic_amplifier

    /** Where the AAR funnel lands (and what `getHomeActivity()` returns). */
    override fun idHomeActivity(): Class<out Activity> = MainActivity::class.java

    /**
     * Hide the device's system navigation bar on every screen. Re-applied on each resume (and one
     * frame later) so it stays hidden after returning from a child activity or the keyboard. Swiping
     * still reveals it transiently — Android does not allow suppressing that.
     */
    private fun hideNavBarEverywhere() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity.javaClass.name.startsWith(NAV_BAR_EXEMPT_PREFIX)) return
                hideNav(activity)
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
    private companion object {
        /** AAR IAP paywall package — these screens keep the system navigation bar (see [hideNavBarEverywhere]). */
        const val NAV_BAR_EXEMPT_PREFIX = "com.brian.base_iap."
    }
    private fun hideNav(activity: Activity) {
        val w = activity.window ?: return
        fun apply() {
            val c = WindowInsetsControllerCompat(w, w.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.navigationBars())
        }
        apply()
        w.decorView.post { apply() }   // re-apply after the first layout pass
    }
}
