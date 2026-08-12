package com.vnnami.applib.utils.ads

import android.content.Context

/**
 * Single source of truth for user's premium state.
 *
 * Priority:
 *   1. Google Billing (live subscription check)
 *   2. SharedPrefs cache (fallback when billing hasn't initialised yet)
 *
 * Usage:
 *   if (PremiumProvider.isPremium(context)) { ... }
 *   PremiumProvider.refresh(context) { newState -> ... }
 */
object PremiumProvider {

    fun isPremium(context: Context): Boolean =
        try {
            IAPUtils.isPremiumOrCached(context)
        } catch (_: Exception) {
            Cached.isPremium(context)
        }

    /** Async refresh from Google Billing. Call after a successful purchase. */
    fun refresh(context: Context, onResult: (isPremium: Boolean) -> Unit = {}) {
        IAPUtils.syncPremiumFromGoogleAsync(context, onResult)
    }

    /** Backend-driven write path. Use after a verified /user or /subs/android response
     *  to make the SharedPrefs cache + every `isPremium()` reader observe the new
     *  state immediately, without waiting for Google Billing's async sync. */
    fun set(context: Context, isPremium: Boolean) {
        Cached.setPremium(context, isPremium)
    }
}