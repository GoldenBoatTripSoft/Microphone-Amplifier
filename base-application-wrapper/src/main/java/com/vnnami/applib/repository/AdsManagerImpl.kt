package com.vnnami.applib.repository

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.util.Consumer
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.nlbn.ads.banner.BannerPlugin
import com.nlbn.ads.callback.AdCallback
import com.nlbn.ads.callback.NativeCallback
import com.nlbn.ads.util.Admob
import com.vnnami.applib.utils.ads.AdsScript
import com.vnnami.applib.utils.Logger
import com.vnnami.applib.utils.ads.PremiumProvider
import com.vnnami.applib.utils.ads.RemoteConfigProvider
import com.brian.base_application.R as AdR
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * [AdsManager] implementation — orchestrates ad loading for the whole app.
 *
 * ## Design decisions
 * - Named **Manager** (not Repository) because it touches both data (Premium state,
 *   Remote Config) and View concerns (inflating layouts, setting visibility).
 * - Premium state is delegated to [PremiumProvider] (single source of truth).
 * - `_isPremiumFlow` allows coroutine-based screens to react to premium changes.
 * - Call [refreshPremiumStatus] right after a successful purchase to keep the flow in sync.
 *
 * ## Singleton
 * Use [getInstance] — safe for multi-thread access.
 */
class AdsManagerImpl private constructor(private val context: Context) : AdsManager {

    companion object {
        @Volatile private var instance: AdsManagerImpl? = null

        @JvmStatic
        fun getInstance(context: Context): AdsManagerImpl =
            instance ?: synchronized(this) {
                instance ?: AdsManagerImpl(context.applicationContext).also { instance = it }
            }
    }

    // ── Premium state ─────────────────────────────────────────────────────────

    private val _isPremiumFlow = MutableStateFlow(PremiumProvider.isPremium(context))

    // Cache the inverted StateFlow once — `_isPremiumFlow.map { !it }` returned a
    // *new* cold Flow on every call, which means every Composable using
    // collectAsState() would re-collect from scratch on each re-subscription.
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private val _shouldShowAdsFlow: StateFlow<Boolean> =
        _isPremiumFlow.map { !it }.stateIn(
            scope = GlobalScope,
            started = SharingStarted.Eagerly,
            initialValue = !_isPremiumFlow.value,
        )

    /** Observe whether ads should be shown (false = premium, skip ads). */
    override fun shouldShowAds(): Flow<Boolean> = _shouldShowAdsFlow

    /** Call after a successful IAP purchase to push the updated state downstream. */
    fun refreshPremiumStatus() {
        PremiumProvider.refresh(context) { isPremium ->
            _isPremiumFlow.value = isPremium
        }
    }

    // ── Banner ────────────────────────────────────────────────────────────────

    // IDs inside layout_banner (from base_application AAR)
    private val ID_BANNER_CONTAINER = AdR.id.banner_container
    private val ID_SHIMMER          = AdR.id.shimmer_container_banner

    /**
     * Load a banner using explicit [container]/[shimmer] views already in your layout.
     * Prefer [showBanner] for the simpler single-slot pattern.
     */
    override fun loadBannerPlugin(
        activity:  Activity,
        container: ViewGroup,
        shimmer:   ViewGroup,
        adUnitKey: String,
        size:      AdsManager.BannerSize
    ) {
        if (PremiumProvider.isPremium(activity)) {
            container.visibility = View.GONE
            shimmer.visibility   = View.GONE
            return
        }
        val adId = resolveAdId(adUnitKey, AdsScript.BANNER_DEV)
        if (adId.isEmpty()) {
            Logger.d("AdsManager: Banner skipped — empty adId for key=$adUnitKey")
            container.visibility = View.GONE
            shimmer.visibility   = View.GONE
            return
        }
        Logger.d("AdsManager: loadBannerPlugin", "adId=$adId, size=$size")
        val config = BannerPlugin.Config().apply {
            defaultAdUnitId           = adId
            defaultRefreshRateSec     = 30
            defaultCBFetchIntervalSec = 30
            defaultBannerType         = size.pluginType
        }
        Admob.getInstance().loadBannerPlugin(activity, container, shimmer, config)
    }

    /**
     * Simpler banner loader — inflates [AdR.layout.layout_banner] internally, injects it into
     * the FrameLayout [container] slot, then starts loading.
     *
     * ## Usage (XML + Kotlin)
     * ```xml
     * <FrameLayout android:id="@+id/bannerAdLayout"
     *     android:layout_width="match_parent"
     *     android:layout_height="wrap_content"
     *     android:visibility="gone" />
     * ```
     * ```kotlin
     * adsRepository.showBanner(activity, binding.bannerAdLayout)
     * ```
     * Premium users are handled automatically — container stays GONE.
     */
    override fun showBanner(
        activity:  Activity,
        container: ViewGroup,
        adKey:     String,
        size:      AdsManager.BannerSize
    ) {
        loadBannerIntoSlot(activity, container, adKey, size)
    }

    /**
     * Core banner-loading implementation (previously AdBannerHelper.load).
     * Inflates layout_banner, wires inner views, and calls [Admob.loadBannerPlugin].
     */
    private fun loadBannerIntoSlot(
        activity:  Activity,
        container: ViewGroup?,
        adKey:     String = "",
        size:      AdsManager.BannerSize = AdsManager.BannerSize.ADAPTIVE
    ) {
        if (container == null) return

        if (PremiumProvider.isPremium(activity)) {
            container.visibility = View.GONE
            Logger.d("AdsManager: Banner skipped — Premium user")
            return
        }

        // Resolve adId BEFORE touching any views — hide and bail if key is unconfigured
        val adId = resolveAdId(adKey, AdsScript.BANNER_DEV)
        if (adId.isEmpty()) {
            Logger.d("AdsManager: Banner skipped — empty adId for key=$adKey")
            container.visibility = View.GONE
            return
        }

        Logger.d("AdsManager: showBanner", "adKey=$adKey, size=$size, adId=$adId")

        // Inflate layout_banner and extract its inner sub-views
        val adView       = LayoutInflater.from(activity).inflate(AdR.layout.layout_banner, null)
        val bannerInner  = adView.findViewById<ViewGroup>(ID_BANNER_CONTAINER)
        val shimmerInner = adView.findViewById<ViewGroup>(ID_SHIMMER)

        if (bannerInner == null || shimmerInner == null) {
            Logger.e("AdsManager: banner_container or shimmer_container_banner not found in layout_banner")
            container.visibility = View.GONE
            return
        }

        // Inject inflated view into the slot and make everything visible
        container.removeAllViews()
        container.addView(adView)
        container.visibility   = View.VISIBLE
        bannerInner.visibility = View.VISIBLE   // starts GONE in AAR XML

        val config = BannerPlugin.Config().apply {
            defaultAdUnitId           = adId
            defaultRefreshRateSec     = 30
            defaultCBFetchIntervalSec = 30
            defaultBannerType         = size.pluginType
        }
        Admob.getInstance().loadBannerPlugin(activity, bannerInner, shimmerInner, config)
    }

    // ── Native ────────────────────────────────────────────────────────────────

    override fun loadNativeAdNoMedia(
        activity:  Activity,
        container: ViewGroup,
        adUnitKey: String,
        size:      AdsManager.NativeAdSize
    ) {
        if (PremiumProvider.isPremium(activity)) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        container.safeSwap(activity, size.shimmerLayoutRes)

        val adId = resolveAdId(adUnitKey, AdsScript.NATIVE_DEV)
        Logger.d("AdsManager: loadNativeAdNoMedia", "key=$adUnitKey, size=$size, adId=$adId")
        if (adId.isEmpty()) {
            container.visibility = View.GONE
            return
        }

        Admob.getInstance().loadNativeAd(activity, adId, object : NativeCallback() {
            override fun onNativeAdLoaded(nativeAd: NativeAd?) {
                super.onNativeAdLoaded(nativeAd)
                try {
                    val adView = LayoutInflater.from(activity)
                        .inflate(size.adLayoutRes, null) as NativeAdView
                    container.safeSwap(adView)
                    Admob.getInstance().pushAdsToViewCustom(nativeAd, adView)
                } catch (e: Exception) {
                    Logger.e("AdsManager: native ad inflate failed: ${e.message}")
                    container.visibility = View.GONE
                }
            }

            override fun onAdFailedToLoad() {
                super.onAdFailedToLoad()
                container.visibility = View.GONE
            }
        })
    }

    /**
     * Load a native ad for in-list injection (RecyclerView).
     * [onShimmerReady] fires immediately with shimmer placeholder.
     * [onAdLoaded] fires on main thread when real ad is ready.
     * [onAdFailed] fires if loading fails or user is premium.
     */
    override fun loadNativeAdForList(
        activity:       Activity,
        adUnitKey:      String,
        size:           AdsManager.NativeAdSize,
        onShimmerReady: (View) -> Unit,
        onAdLoaded:     (View) -> Unit,
        onAdFailed:     () -> Unit
    ) = loadNativeAdForListInternal(activity, adUnitKey, size, onShimmerReady, onAdLoaded, onAdFailed, 0L)

    /**
     * Core in-list native loader. [Admob.loadNativeAd] (nlbn) has no built-in timeout,
     * so when [timeoutMs] > 0 we arm a Handler that fires [onAdFailed] if neither
     * success nor failure arrives in time — prevents callers (e.g. onboarding) from
     * blocking forever when the SDK never calls back. An [AtomicBoolean] guarantees
     * exactly one of {loaded, failed, timeout} wins.
     */
    private fun loadNativeAdForListInternal(
        activity:       Activity,
        adUnitKey:      String,
        size:           AdsManager.NativeAdSize,
        onShimmerReady: (View) -> Unit,
        onAdLoaded:     (View) -> Unit,
        onAdFailed:     () -> Unit,
        timeoutMs:      Long
    ) {
        if (PremiumProvider.isPremium(activity)) { onAdFailed(); return }

        val shimmer = LayoutInflater.from(activity).inflate(size.shimmerLayoutRes, null)
        onShimmerReady(shimmer)

        val adId = resolveAdId(adUnitKey, AdsScript.NATIVE_DEV)
        Logger.d("AdsManager: loadNativeAdForList", "key=$adUnitKey, size=$size, adId=$adId, timeoutMs=$timeoutMs")
        if (adId.isEmpty()) {
            onAdFailed()
            return
        }

        val done = AtomicBoolean(false)
        val handler = Handler(Looper.getMainLooper())
        val timeoutRunnable: Runnable? = if (timeoutMs > 0) Runnable {
            if (done.compareAndSet(false, true)) {
                Logger.d("AdsManager: native timeout ${timeoutMs}ms — key=$adUnitKey")
                onAdFailed()
            }
        } else null
        timeoutRunnable?.let { handler.postDelayed(it, timeoutMs) }

        Admob.getInstance().loadNativeAd(activity, adId, object : NativeCallback() {
            override fun onNativeAdLoaded(nativeAd: NativeAd?) {
                super.onNativeAdLoaded(nativeAd)
                if (!done.compareAndSet(false, true)) return
                timeoutRunnable?.let { handler.removeCallbacks(it) }
                try {
                    val adView = LayoutInflater.from(activity)
                        .inflate(size.adLayoutRes, null) as NativeAdView
                    Admob.getInstance().pushAdsToViewCustom(nativeAd, adView)
                    onAdLoaded(adView)
                } catch (e: Exception) {
                    Logger.e("AdsManager: loadNativeAdForList failed: ${e.message}")
                    onAdFailed()
                }
            }

            override fun onAdFailedToLoad() {
                super.onAdFailedToLoad()
                if (!done.compareAndSet(false, true)) return
                timeoutRunnable?.let { handler.removeCallbacks(it) }
                onAdFailed()
            }
        })
    }

    // ── Interstitial ──────────────────────────────────────────────────────────

    override fun showInterstitial(
        activity: Activity,
        adUnitKey: String,
        onShowAd: () -> Unit,
        onComplete: () -> Unit
    ) {
        if (PremiumProvider.isPremium(activity)) {
            Logger.d("AdsRepo: Interstitial skipped — Premium")
            onShowAd()
            onComplete()
            return
        }

        onShowAd()
        val adId = resolveAdId(adUnitKey, AdsScript.INTER_DEV)
        if (adId.isEmpty()) {
            Logger.d("AdsRepo: Missing ad ID for $adUnitKey")
            onComplete()
            return
        }
        Logger.d("AdsRepo: showInterstitial", "adId=$adUnitKey, adId=$adId")

        // [onComplete] is the caller's "you may navigate now" signal, and this interface promises it
        // fires when the ad is closed, failed OR skipped. Every terminal nlbn callback is therefore
        // wired to it — a load failure used to be swallowed here, which is what forced call sites to
        // run their own timer, and a timer cannot tell "never showed" apart from "showing right now,
        // user has not closed it yet". That guess is what let a screen open UNDERNEATH a live
        // interstitial, leaving the ad stranded in the back stack to reappear on the way back.
        //
        // nlbn may deliver several of these for one request (a failure is normally followed by
        // onNextAction), so the latch keeps the caller's side effect single-shot.
        val done = AtomicBoolean(false)
        val complete = { reason: String ->
            if (done.compareAndSet(false, true)) {
                Logger.d("AdsRepo: interstitial complete", "key=$adUnitKey reason=$reason")
                onComplete()
            }
        }

        Admob.getInstance().loadAndShowInter(activity, adId, 8_000, 100, object : AdCallback() {
            override fun onNextAction() { super.onNextAction(); complete("next_action") }
            override fun onAdClosed() { super.onAdClosed(); complete("ad_closed") }
            override fun onAdFailedToLoad(e: LoadAdError?) {
                super.onAdFailedToLoad(e)
                Logger.e("AdsRepo: Interstitial failed to load — ${e?.message}")
                complete("failed_to_load")
            }
            override fun onAdFailedToShow(e: AdError?) {
                super.onAdFailedToShow(e)
                Logger.e("AdsRepo: Interstitial failed to show — ${e?.message}")
                complete("failed_to_show")
            }
        })
    }

    // ── Java-friendly overloads ────────────────────────────────────────────────
    // The interface methods take Kotlin function types (`() -> Unit`); these wrappers
    // accept Runnable/Consumer so View-based (Java) screens can call them cleanly:
    //   mgr.showInterstitial(this, AdsScript.INTER_X, () -> next());

    /** Java-friendly interstitial: only an onComplete [Runnable]. */
    fun showInterstitial(activity: Activity, adUnitKey: String, onComplete: Runnable) {
        showInterstitial(activity, adUnitKey, onShowAd = {}, onComplete = { onComplete.run() })
    }

    /** Java-friendly in-list native loader using [Consumer]/[Runnable] callbacks. */
    fun loadNativeAdForList(
        activity:       Activity,
        adUnitKey:      String,
        size:           AdsManager.NativeAdSize,
        onShimmerReady: Consumer<View>,
        onAdLoaded:     Consumer<View>,
        onAdFailed:     Runnable
    ) = loadNativeAdForListInternal(
        activity, adUnitKey, size,
        { onShimmerReady.accept(it) }, { onAdLoaded.accept(it) }, { onAdFailed.run() }, 0L
    )

    /** Java-friendly in-list native loader with a [timeoutMs] safety net (onAdFailed if exceeded). */
    fun loadNativeAdForList(
        activity:       Activity,
        adUnitKey:      String,
        size:           AdsManager.NativeAdSize,
        onShimmerReady: Consumer<View>,
        onAdLoaded:     Consumer<View>,
        onAdFailed:     Runnable,
        timeoutMs:      Long
    ) = loadNativeAdForListInternal(
        activity, adUnitKey, size,
        { onShimmerReady.accept(it) }, { onAdLoaded.accept(it) }, { onAdFailed.run() }, timeoutMs
    )

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun resolveAdId(key: String, bannerMain: String): String =
        bannerMain.takeIf { it.isNotBlank() }?.trim()
            ?: RemoteConfigProvider.get().getAdsConfigValue(key)?.trim() ?: ""
}

// ── ViewGroup extension helpers ───────────────────────────────────────────────

/** Replace all children with a freshly-inflated [layoutRes]. */
private fun ViewGroup.safeSwap(activity: Activity, layoutRes: Int) {
    try {
        removeAllViews()
        addView(LayoutInflater.from(activity).inflate(layoutRes, null))
    } catch (e: Exception) {
        Logger.e("safeSwap inflate failed: ${e.message}")
    }
}

/** Replace all children with [view]. */
private fun ViewGroup.safeSwap(view: View) {
    removeAllViews()
    addView(view)
}
