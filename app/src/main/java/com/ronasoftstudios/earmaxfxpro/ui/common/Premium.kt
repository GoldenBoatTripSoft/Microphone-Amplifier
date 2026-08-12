package com.ronasoftstudios.earmaxfxpro.ui.common

import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.utils.ads.PremiumProvider

/** Play's billing callbacks can land off the main thread; view work is hopped back through this. */
private val mainHandler = Handler(Looper.getMainLooper())

/**
 * Reactive premium state for every upsell surface in the app: publishes to [onChange] now (cached,
 * pre-first-frame) and on every resume, plus once more whenever Play's async sync changes the answer.
 * **Call from `onCreate`.**
 *
 * This is the **View/XML equivalent of the scaffold's Compose `rememberIsPremium()`** — this app has
 * no Compose, so the same contract is expressed as a lifecycle-bound binder instead of a composable:
 * the value is re-read on every `ON_RESUME` and refreshed against Play, never read once and cached in
 * a field. Reading it once is the bug this helper exists to prevent: the user leaves for the paywall,
 * buys, comes back — and a one-shot read still says "not premium", so the crown and the "Remove Ads"
 * row are still sitting there inviting a second purchase.
 *
 * Two reasons it is not just a bare `PremiumProvider.isPremium()` at the call site:
 *  - **No flash of upsell.** [PremiumProvider] answers synchronously from the SharedPrefs cache, so
 *    calling this from `onCreate` applies the right visibility *before the first frame*. Play's own
 *    answer is asynchronous and arrives later; it only ever corrects the cache.
 *  - **Reactive.** The `ON_RESUME` pass + async callback re-publish the flag, so returning from the
 *    paywall hides the upsell immediately without the screen having to be recreated.
 *
 * [onChange] runs on the main thread and only fires on an actual change, so it is safe to drive
 * visibility, adapter refreshes and anything else directly from it.
 */
fun AppCompatActivity.bindIsPremium(onChange: (isPremium: Boolean) -> Unit) {
    var published: Boolean? = null

    fun publish(isPremium: Boolean) {
        if (published == isPremium) return
        published = isPremium
        Logger.d("PREMIUM_STATE", "screen=${javaClass.simpleName} isPremium=$isPremium")
        onChange(isPremium)
    }

    // Cached/billing snapshot, synchronous: from onCreate this lands before the screen is drawn.
    publish(PremiumProvider.isPremium(this))

    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onResume(owner: LifecycleOwner) {
            publish(PremiumProvider.isPremium(this@bindIsPremium))
            // Ask Play (async). Its callback can arrive on a billing thread and after the user has
            // left, hence the main-thread hop and the isFinishing guard.
            PremiumProvider.refresh(this@bindIsPremium) { isPremium ->
                mainHandler.post { if (!isFinishing && !isDestroyed) publish(isPremium) }
            }
        }
    })
}
