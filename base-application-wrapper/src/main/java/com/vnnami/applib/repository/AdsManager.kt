package com.vnnami.applib.repository

import android.app.Activity
import android.view.ViewGroup
import com.nlbn.ads.banner.BannerPlugin
import com.brian.base_application.R as AdR
import kotlinx.coroutines.flow.Flow

/**
 * Contract for ad operations across the app.
 *
 * Named **Manager** (not Repository) intentionally: this interface covers
 * both config-data concerns (premium state, remote config) and
 * view-binding concerns (inflating, showing, hiding ad slots).
 */
interface AdsManager {

    // ── Native Ad Size presets ─────────────────────────────────────────────────

    /**
     * Preset styles for native ads. Pass to [loadNativeAdNoMedia] or [loadNativeAdForList].
     *
     * | Style      | Shimmer layout                  | Ad layout                         | Use case |
     * |------------|---------------------------------|-----------------------------------|----------|
     * | SMALL      | `ads_native_shimer_small`       | `ads_native_bot_no_media_short`   | Injected in lists (row 2) |
     * | DEFAULT    | `ads_native_bot_loading`        | `ads_native_bot`                  | Bottom-of-screen (large) |
     * | EXTENDED   | `ads_native_bot_loading`        | `ads_native_bot`                  | Full-width bottom (same as DEFAULT, can override later) |
     */
    enum class NativeAdSize(
        val shimmerLayoutRes: Int,
        val adLayoutRes:      Int
    ) {
        /** Compact — designed for in-list injection (e.g. Channel row 2, Scan bottom). */
        SMALL(
            shimmerLayoutRes = AdR.layout.ads_native_shimer_small,
            adLayoutRes      = AdR.layout.ads_native_bot_no_media_short
        ),
        /** Compact — designed for in-list injection (e.g. Channel row 2, Scan bottom). */
        NORMAL(
            shimmerLayoutRes = AdR.layout.ads_native_loading,
            adLayoutRes      = AdR.layout.ads_native_bot_no_media
        ),

        /** Standard full-width — bottom of screen, no media. */
        DEFAULT(
            shimmerLayoutRes = AdR.layout.ads_native_bot_loading,
            adLayoutRes      = AdR.layout.ads_native_bot
        ),

        /** Extended / taller — same underlying layouts as DEFAULT, semantic alias for clarity. */
        EXTENDED(
            shimmerLayoutRes = AdR.layout.ads_native_bot_loading,
            adLayoutRes      = AdR.layout.ads_native_bot
        )
    }

    /**
     * Preset sizes for banner ads.
     *
     * | Size       | Description                         | Typical height |
     * |------------|-------------------------------------|----------------|
     * | ADAPTIVE   | Anchored adaptive (recommended)     | ~50–60 dp      |
     * | STANDARD   | Classic 320×50 fixed banner          | 50 dp          |
     */
    enum class BannerSize(internal val pluginType: BannerPlugin.BannerType) {
        /** Anchored adaptive banner — recommended for most screens. */
        ADAPTIVE(BannerPlugin.BannerType.Adaptive),

        /** Classic fixed 320×50 banner. */
        STANDARD(BannerPlugin.BannerType.Standard),

        /** Collapsible banner anchored to the bottom — used by the Home screen. */
        COLLAPSIBLE_BOTTOM(BannerPlugin.BannerType.CollapsibleBottom)
    }

    // ── Premium ────────────────────────────────────────────────────────────────

    /** Observes whether ads should be displayed (false = premium, skip ads). */
    fun shouldShowAds(): Flow<Boolean>

    // ── Banner ─────────────────────────────────────────────────────────────────

    /**
     * Load a banner using explicit [container]/[shimmer] views already present in your layout.
     * Prefer [showBanner] when you only have a single FrameLayout slot.
     */
    fun loadBannerPlugin(
        activity:  Activity,
        container: ViewGroup,
        shimmer:   ViewGroup,
        adUnitKey: String,
        size:      BannerSize = BannerSize.ADAPTIVE
    )

    /**
     * Load a banner into [container] (single FrameLayout slot).
     * Inflates `layout_banner` internally — just pass the FrameLayout slot.
     * Premium users are handled automatically (container stays GONE).
     *
     * ```kotlin
     * adsManager.showBanner(activity, binding.bannerAdLayout, AdsScript.BANNER_REMOTE)
     * adsManager.showBanner(activity, binding.bannerAdLayout, AdsScript.BANNER_REMOTE, BannerSize.STANDARD)
     * ```
     */
    fun showBanner(
        activity:  Activity,
        container: ViewGroup,
        adKey:     String,
        size:      BannerSize = BannerSize.ADAPTIVE
    )

    // ── Native ─────────────────────────────────────────────────────────────────

    /**
     * Loads a Native Ad (no media) into [container].
     *
     * @param size  Layout preset — see [NativeAdSize]. Defaults to [NativeAdSize.DEFAULT].
     *
     * ```kotlin
     * // Default (large, bottom of screen)
     * adsManager.loadNativeAdNoMedia(activity, binding.nativeContainer, AdsScript.NATIVE_SCAN)
     *
     * // Small (compact, for lists)
     * adsManager.loadNativeAdNoMedia(activity, binding.nativeContainer, AdsScript.NATIVE_SCAN, NativeAdSize.SMALL)
     * ```
     */
    fun loadNativeAdNoMedia(
        activity:  Activity,
        container: ViewGroup,
        adUnitKey: String,
        size:      NativeAdSize = NativeAdSize.DEFAULT
    )

    /**
     * Loads a Native Ad for injection into a RecyclerView list.
     * - [onShimmerReady] fires immediately with a shimmer placeholder [View].
     * - [onAdLoaded]     fires on main thread when the real ad [View] is ready.
     * - [onAdFailed]     fires if loading fails or user is premium.
     *
     * @param size  Layout preset — see [NativeAdSize]. Defaults to [NativeAdSize.SMALL].
     */
    fun loadNativeAdForList(
        activity:       Activity,
        adUnitKey:      String,
        size:           NativeAdSize    = NativeAdSize.SMALL,
        onShimmerReady: (android.view.View) -> Unit,
        onAdLoaded:     (android.view.View) -> Unit,
        onAdFailed:     ()              -> Unit = {}
    )

    // ── Interstitial ───────────────────────────────────────────────────────────

    /**
     * Shows an interstitial ad.
     * @param onShowAd  Fired immediately when the ad process starts (non-blocking hook).
     * @param onComplete Fired when the ad is closed, failed, or skipped.
     */
    fun showInterstitial(
        activity:  Activity,
        adUnitKey: String,
        onShowAd:  () -> Unit = {},
        onComplete: () -> Unit
    )
}
