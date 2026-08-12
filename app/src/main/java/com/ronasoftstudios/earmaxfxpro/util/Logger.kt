package com.ronasoftstudios.earmaxfxpro.util

import android.util.Log
import com.ronasoftstudios.earmaxfxpro.BuildConfig

/**
 * Vendored verbatim from the scaffold's `base-application-wrapper`
 * (`com.vnnami.applib.utils.Logger`) — same tag, same API, same debug/release behaviour. Every
 * screen / dialog / click / backend trace in this app goes through it.
 *
 * Why vendored rather than used from the wrapper: this predates the ads work, when the wrapper was not
 * on the app's classpath at all. It stays vendored now that the wrapper IS a dependency — every trace
 * in the app already routes through this object, and both loggers write the same `VN_NAMI` tag, so
 * swapping it would churn every screen for no behavioural change.
 *
 * In **release** builds:
 *   - d/i/v are no-ops (constants folded out by R8 thanks to `BuildConfig.DEBUG`).
 *   - w/e still print but skip the expensive stack-trace walk for caller info.
 *
 * In **debug** builds we keep the (FileName:Line) prefix for clickable logcat links.
 */
object Logger {

    private const val TAG = "VN_NAMI"
    private val DEBUG = BuildConfig.DEBUG

    private fun getCallerInfo(): String {
        if (!DEBUG) return ""
        val elements = Thread.currentThread().stackTrace
        val loggerClassName = Logger::class.java.name
        for (i in 2 until elements.size) {
            val element = elements[i]
            if (element.className != loggerClassName && !element.className.startsWith("java.lang.Thread")) {
                return "(${element.fileName}:${element.lineNumber}) "
            }
        }
        return ""
    }

    private fun buildMessage(description: String, params: Any?): String {
        val callerInfo = getCallerInfo()
        return if (params != null) "$callerInfo$description | Params: $params" else "$callerInfo$description"
    }

    fun d(description: String, params: Any? = null) {
        if (!DEBUG) return
        Log.d(TAG, buildMessage(description, params))
    }

    fun e(description: String, params: Any? = null, throwable: Throwable? = null) {
        val msg = buildMessage(description, params)
        if (throwable != null) Log.e(TAG, msg, throwable) else Log.e(TAG, msg)
    }

    fun i(description: String, params: Any? = null) {
        if (!DEBUG) return
        Log.i(TAG, buildMessage(description, params))
    }

    fun w(description: String, params: Any? = null, throwable: Throwable? = null) {
        val msg = buildMessage(description, params)
        if (throwable != null) Log.w(TAG, msg, throwable) else Log.w(TAG, msg)
    }

    fun v(description: String, params: Any? = null) {
        if (!DEBUG) return
        Log.v(TAG, buildMessage(description, params))
    }
}
