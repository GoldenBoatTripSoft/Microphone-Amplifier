package com.vnnami.applib.utils.ads

import android.content.Context

object Cached {
    private const val CACHE_NAME = "RECOVERY_FILE_X"

    private const val KEY_SHARE_ACTIVITY_OPENS = "key_share_activity_opens"
    private const val KEY_HAS_RATED = "key_has_rated"
    private const val KEY_AD = "key_ad"
    private const val KEY_PREMIUM = "key_premium"


    fun incrementShareActivityOpens(context: Context) {
        val sp = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val currentOpens = sp.getInt(KEY_SHARE_ACTIVITY_OPENS, 0)
        sp.edit().putInt(KEY_SHARE_ACTIVITY_OPENS, currentOpens + 1).apply()
    }

    fun getShareActivityOpens(context: Context): Int {
        return context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SHARE_ACTIVITY_OPENS, 0)
    }

    fun setHasRated(context: Context, hasRated: Boolean) {
        context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HAS_RATED, hasRated).apply()
    }

    fun hasRated(context: Context): Boolean {
        return context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAS_RATED, false)
    }

    // AD
    fun setAD(ctx: Context, z: Boolean) {
        val sp = ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val e = sp.edit()
        e.putBoolean(KEY_AD, z)
        e.apply()
    }

    fun isAD(ctx: Context): Boolean {
        val sp = ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        return sp.getBoolean(KEY_AD, true)
    }

    fun resetAD(ctx: Context) {
        val sp = ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val e = sp.edit()
        e.remove(KEY_AD)
        e.apply()
    }

    // PREMIUM
    fun setPremium(ctx: Context, premium: Boolean) {
        ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PREMIUM, premium)
            .apply()
    }

    fun isPremium(ctx: Context): Boolean {
        return ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PREMIUM, false)
    }
    const val KEY_OPEN_COUNT = "key_result_recovery_success"

    const val KEY_RECOVERY_SUCCESS_COUNT = "key_recovery_success_count"

    fun increaseRecoverySuccess(ctx: Context) {
        val prefs = ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_RECOVERY_SUCCESS_COUNT, 0) + 1
        prefs.edit().putInt(KEY_RECOVERY_SUCCESS_COUNT, count).apply()
    }

    fun shouldShowPremiumRecoverySuccess3(ctx: Context): Boolean {
        val count = ctx.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_RECOVERY_SUCCESS_COUNT, 0)

        return count >= 3
    }
}
