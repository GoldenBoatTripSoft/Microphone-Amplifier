package com.vnnami.applib.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.vnnami.applib.R
import com.vnnami.applib.utils.Logger

/**
 * Shared "use this feature for free today?" reward-gate dialog for non-premium users on a gated
 * action. Two ways forward — watch a rewarded ad, or upgrade to Premium. Ported into the wrapper so
 * every GB app reuses the same look; call [show] with the callbacks.
 *
 * Exactly one of [onWatchAd] / [onBuyPremium] / [onCancel] fires. [onCancel] covers the close (✕),
 * an outside tap, or back — so callers can undo any optimistic UI.
 */
object RewardGateDialog {

    fun show(
        activity: Activity,
        onWatchAd: () -> Unit,
        onBuyPremium: () -> Unit,
        onCancel: () -> Unit = {},
        used: Int = 0,
        limit: Int = 1,
    ) {
        if (activity.isFinishing || activity.isDestroyed) { onCancel(); return }
        Logger.d("RewardGate DIALOG show", "screen=${activity.javaClass.simpleName}")

        val view = activity.layoutInflater.inflate(R.layout.dialog_reward_choice, null)
        val dialog = Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(view)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setCanceledOnTouchOutside(true)
        }

        val watch = view.findViewById<TextView>(R.id.tv_watch_ad)
        val premium = view.findViewById<TextView>(R.id.tv_buy_premium)
        val glowHost = view.findViewById<android.view.View>(R.id.frame_premium)
        val close = view.findViewById<ImageView>(R.id.im_close)

        // Pulsing gold halo + gentle breathe on the Premium button so it reads as the hero option.
        val glowDrawable = glowHost.background
        val glow = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 850
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                glowDrawable?.alpha = (70 + f * 170).toInt()
                val s = 1f + f * 0.025f
                premium.scaleX = s
                premium.scaleY = s
            }
            start()
        }

        // Daily free-use counter, e.g. "Free today: 0/1"; when spent, disable Watch (Premium only).
        val rewardCount = view.findViewById<TextView>(R.id.tv_reward_count)
        rewardCount.text = activity.getString(R.string.reward_gate_count, used, limit)

        var chosen = false
        if (used >= limit) {
            watch.isEnabled = false
            watch.alpha = 0.4f
            watch.text = activity.getString(R.string.reward_gate_used_today)
            // Free quota spent → dim the counter too, so only the Premium button reads as active.
            rewardCount.alpha = 0.4f
        } else {
            watch.setOnClickListener {
                chosen = true; Logger.d("RewardGate CHOICE", "watch_ad"); dialog.dismiss(); onWatchAd()
            }
        }
        premium.setOnClickListener {
            chosen = true; Logger.d("RewardGate CHOICE", "buy_premium"); dialog.dismiss(); onBuyPremium()
        }
        close.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener {
            glow.cancel()
            if (!chosen) { Logger.d("RewardGate CHOICE", "cancel"); onCancel() }
        }
        dialog.show()
    }
}
