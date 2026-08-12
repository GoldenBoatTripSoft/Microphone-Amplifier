package com.vnnami.applib.utils

import android.util.Log
import com.vnnami.applib.BuildConfig

/**
 * Custom Logger object for the application.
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
