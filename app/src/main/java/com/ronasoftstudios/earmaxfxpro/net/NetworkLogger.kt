package com.ronasoftstudios.earmaxfxpro.net

import com.ronasoftstudios.earmaxfxpro.util.Logger
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.util.concurrent.TimeUnit

/**
 * Backend tracing, per the brief: *"Nếu có call tới BE: URL cần in log curl, request, response."*
 *
 * Every request that goes through [ApiClient.client] logs three lines through the wrapper's
 * [Logger] (tag `VN_NAMI`):
 *   - `BE_CURL`     — a copy-pasteable `curl` command reproducing the request
 *   - `BE_REQUEST`  — method, URL, headers, body
 *   - `BE_RESPONSE` — status, duration, headers, body
 *
 * **Scope note:** the cloned app makes no backend calls of its own — Mic Amplifier is entirely local
 * (mic capture -> AudioEffect -> speaker), and the only URLs in the sample's resources are the
 * privacy/terms links, which open in a browser. The sample's real network traffic all belongs to the
 * ad/analytics SDKs, which the brief says to skip. This is therefore the tracing spine, wired and
 * ready: any HTTP call added later routes through [ApiClient] and is logged in full.
 */
object NetworkLogger : Interceptor {

    /** Don't dump megabytes of a binary body into logcat. */
    private const val MAX_BODY_CHARS = 8_000

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        Logger.d("BE_CURL", toCurl(request))
        Logger.d(
            "BE_REQUEST",
            "method=${request.method} url=${request.url}\n" +
                    "headers=\n${headers(request)}" +
                    "body=${bodyOf(request)}"
        )

        val start = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: Exception) {
            Logger.e("BE_FAILURE", "url=${request.url}", e)
            throw e
        }
        val tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        // peekBody leaves the real body stream intact for the caller.
        val bodyText = runCatching { response.peekBody(MAX_BODY_CHARS.toLong()).string() }
            .getOrElse { "<unreadable: ${it.message}>" }

        Logger.d(
            "BE_RESPONSE",
            "code=${response.code} ${response.message} url=${request.url} took=${tookMs}ms\n" +
                    "headers=\n${response.headers.joinToString("") { (n, v) -> "  $n: $v\n" }}" +
                    "body=$bodyText"
        )
        return response
    }

    private fun headers(request: Request) =
        request.headers.joinToString("") { (n, v) -> "  $n: $v\n" }

    private fun bodyOf(request: Request): String {
        val body = request.body ?: return "<none>"
        if (body.isDuplex() || body.isOneShot()) return "<streamed>"
        return runCatching {
            Buffer().also { body.writeTo(it) }.readUtf8().take(MAX_BODY_CHARS)
        }.getOrElse { "<unreadable: ${it.message}>" }
    }

    /** Build an equivalent `curl` command so a failing call can be replayed from a terminal. */
    private fun toCurl(request: Request): String {
        val sb = StringBuilder("curl -X ${request.method}")
        request.headers.forEach { (n, v) -> sb.append(" \\\n  -H '$n: $v'") }
        request.body?.let { b ->
            if (!b.isDuplex() && !b.isOneShot()) {
                val text = runCatching { Buffer().also { b.writeTo(it) }.readUtf8() }.getOrDefault("")
                if (text.isNotEmpty()) sb.append(" \\\n  -d '${text.replace("'", "'\\''")}'")
            }
        }
        sb.append(" \\\n  '${request.url}'")
        return sb.toString()
    }
}

/** Shared HTTP client. Any backend call must go through this so it is traced. */
object ApiClient {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(NetworkLogger)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
