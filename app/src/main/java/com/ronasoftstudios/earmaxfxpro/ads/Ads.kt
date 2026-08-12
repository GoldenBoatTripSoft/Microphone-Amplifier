package com.ronasoftstudios.earmaxfxpro.ads

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.repository.AdsManager
import com.vnnami.applib.repository.AdsManagerImpl
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app-side ad surface. This screen stack is View/XML based, so it talks to the scaffold's
 * [AdsManagerImpl] directly instead of going through the wrapper's Compose helpers
 * (`BannerAdView` / `NativeAdView` / `rememberShowInterstitial`) — same manager, same
 * `AdsScript` keys, same premium auto-hide, just the View-facing entry points.
 *
 * Placement rules live in docs/AD_PLACEMENTS.md; this file only implements them.
 */

/**
 * Load the screen's bottom banner into [slot].
 *
 * [slot] must be the **last view pinned to the window bottom** (below any bottom bar the screen has,
 * content constrained above it). Padding by the navigation-bar inset keeps the creative clear of the
 * system bar: this app hides that bar app-wide, so the inset is normally 0, but it comes back while
 * the bar is transiently swiped up.
 *
 * Premium users and unconfigured keys are handled inside the manager — the slot just stays GONE.
 */
fun Activity.showBottomBanner(
    slot: FrameLayout,
    adKey: String,
    size: AdsManager.BannerSize = AdsManager.BannerSize.ADAPTIVE
) {
    ViewCompat.setOnApplyWindowInsetsListener(slot) { v, insets ->
        v.updatePadding(bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
        insets
    }
    Logger.d("ADS_BANNER", "key=$adKey screen=${javaClass.simpleName}")
    AdsManagerImpl.getInstance(this).showBanner(this, slot, adKey, size)
}

/**
 * Navigation tax: show the interstitial for [adKey], then run [next] — the `showInter(key) { pop() }`
 * shape. Use it for forward navigation into a feature screen and for back-to-home, never for a core
 * action (LISTEN / RECORD / play) and never right after a rewarded ad.
 *
 * [next] runs **exactly once**, and runs even when the ad does not — but it is driven purely by
 * `AdsManagerImpl.showInterstitial`'s `onComplete`, which now fires on every terminal outcome
 * (closed / failed to load / failed to show / skipped). There is deliberately **no timer**.
 *
 * There used to be a 12s watchdog here, for the era when a load failure was swallowed and left the
 * button dead. It caused a worse bug than it fixed: nlbn burns ~9s before the creative appears, so
 * the watchdog routinely fired while the ad was on screen and `startActivity` pushed the next screen
 * ON TOP of the live `AdActivity` — same task, so the ad was not closed, just buried. It resurfaced
 * when the user came back, looking like a second unexplained ad. A timer fundamentally cannot tell
 * "never showed" apart from "showing right now", so the fix belongs at the callback, not here.
 *
 * Navigation is still skipped when the host activity is already finishing, so a late callback cannot
 * navigate a dead screen.
 */
fun Activity.showInterThen(adKey: String, next: () -> Unit) {
    val fired = AtomicBoolean(false)
    val proceed = proceed@{ reason: String ->
        if (!fired.compareAndSet(false, true)) return@proceed
        if (isFinishing || isDestroyed) {
            Logger.d("ADS_INTER_SKIP_NAV", "key=$adKey reason=$reason state=finishing")
            return@proceed
        }
        Logger.d("ADS_INTER_DONE", "key=$adKey reason=$reason")
        next()
    }

    Logger.d("ADS_INTER", "key=$adKey screen=${javaClass.simpleName}")
    AdsManagerImpl.getInstance(this)
        .showInterstitial(this, adKey, onShowAd = {}, onComplete = { proceed("ad_complete") })
}

/**
 * Where in-list natives go, per the placement rules: one after the **first** card, then one every
 * **4** cards from there. In display positions that is 1, 6, 11, … — the ad occupies a real adapter
 * slot, so the content index has to be shifted by the ads above it.
 *
 * ```
 * pos 0 = card 0   pos 1 = AD 0   pos 2 = card 1   …   pos 5 = card 4   pos 6 = AD 1
 * ```
 */
object InListAds {

    /** Display position of the first native (i.e. straight after card #1). */
    private const val FIRST_AD_POSITION = 1

    /** Cards between consecutive natives. */
    private const val EVERY = 4

    private const val STRIDE = EVERY + 1

    /** Natives shown for [contentCount] real cards (0 cards ⇒ no ad at all). */
    fun adCount(contentCount: Int): Int =
        if (contentCount <= 0) 0 else (contentCount - 1) / EVERY + 1

    /** Adapter item count = cards + injected natives. */
    fun itemCount(contentCount: Int): Int = contentCount + adCount(contentCount)

    fun isAd(position: Int): Boolean = position % STRIDE == FIRST_AD_POSITION

    /** Index into the backing list for a non-ad [position]. */
    fun contentIndex(position: Int): Int = position - adsBefore(position)

    /** 0-based ordinal of the native at an ad [position] — its identity for load/cache purposes. */
    fun adIndex(position: Int): Int = position / STRIDE

    private fun adsBefore(position: Int): Int = (position + EVERY) / STRIDE
}

/**
 * Loads and caches the in-list natives of one list.
 *
 * A RecyclerView recycles ad rows like any other, so this keeps state per **ad ordinal**
 * ([InListAds.adIndex]) rather than per holder:
 *  - a loaded ad view is reused on rebind instead of burning a fresh request (and a fresh impression);
 *  - the newest container for an ordinal is tracked in [hosts], so an in-flight callback lands on the
 *    row that is actually on screen — never on a recycled one showing something else;
 *  - a failed ordinal (which includes the ship-dark case of an empty unit id) collapses its whole row
 *    so no blank gap or mis-click spacer is left behind.
 *
 * [size] defaults to the no-media compact layout, which is the one meant for in-list injection.
 */
class ListNativeAds(
    private val activity: Activity,
    private val adKey: String,
    private val size: AdsManager.NativeAdSize = AdsManager.NativeAdSize.SMALL
) {

    private val loaded = mutableMapOf<Int, View>()
    private val failed = mutableSetOf<Int>()
    private val pending = mutableSetOf<Int>()
    private val hostRows = mutableMapOf<Int, View>()
    private val hostSlots = mutableMapOf<Int, FrameLayout>()

    /**
     * Bind the native ordinal [adIndex] into [container]; [row] is the whole ad row (spacers
     * included), collapsed when there is nothing to show.
     */
    fun bind(row: View, container: FrameLayout, adIndex: Int) {
        hostRows[adIndex] = row
        hostSlots[adIndex] = container

        loaded[adIndex]?.let { row.collapsed(false); container.attach(it); return }
        if (adIndex in failed) { row.collapsed(true); return }

        row.collapsed(false)
        if (!pending.add(adIndex)) return   // request already in flight for this ordinal

        AdsManagerImpl.getInstance(activity).loadNativeAdForList(
            activity, adKey, size,
            onShimmerReady = { shimmer -> hostSlots[adIndex]?.attach(shimmer) },
            onAdLoaded = { ad ->
                pending -= adIndex
                loaded[adIndex] = ad
                Logger.d("ADS_NATIVE_LOADED", "key=$adKey slot=$adIndex")
                hostRows[adIndex]?.collapsed(false)
                hostSlots[adIndex]?.attach(ad)
            },
            onAdFailed = {
                pending -= adIndex
                failed += adIndex
                Logger.d("ADS_NATIVE_SKIPPED", "key=$adKey slot=$adIndex")
                hostRows[adIndex]?.collapsed(true)
            }
        )
    }

    /**
     * Collapse (or restore) a whole ad row.
     *
     * `isVisible = false` is NOT enough here: [row] is a RecyclerView **item view**, and
     * LinearLayoutManager measures and lays out its children whether or not they are GONE. The row
     * kept its two 24dp mis-click spacers (plus whatever height the shimmer had already given the
     * container), so a skipped native left a visible hole between two cards — which is exactly what
     * docs/AD_PLACEMENTS.md §5 promises it will not do. Zeroing the item's layout height is what
     * actually removes it from the list.
     */
    private fun View.collapsed(collapsed: Boolean) {
        isVisible = !collapsed
        val lp = layoutParams ?: return
        val wanted = if (collapsed) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        if (lp.height != wanted) {
            lp.height = wanted
            layoutParams = lp
        }
    }

    private fun FrameLayout.attach(view: View) {
        if (view.parent === this) return
        (view.parent as? ViewGroup)?.removeView(view)
        removeAllViews()
        addView(view)
    }
}
