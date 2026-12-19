package com.kinderman.pudinzinho.data.network

import okhttp3.Interceptor
import okhttp3.Response
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Fail-fast per-host budgets shared by every derived OkHttp client; never sleeps or queues retries. */
class ApiRequestGuard(
    private val limits: Map<String, Limit> = DEFAULT_LIMITS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : Interceptor {
    data class Limit(val perMinute: Int, val concurrent: Int)
    private data class Host(val starts: ArrayDeque<Long> = ArrayDeque(), var active: Int = 0, var retryAt: Long = 0)
    private val hosts = mutableMapOf<String, Host>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val key = chain.request().url.host
        val limit = limits[key] ?: Limit(60, 4)
        val host = synchronized(hosts) {
            val host = hosts.getOrPut(key) { Host() }
            val now = nowMs()
            while (host.starts.firstOrNull()?.let { now - it >= 60_000 } == true) host.starts.removeFirst()
            val retry = when {
                now < host.retryAt -> host.retryAt - now
                host.active >= limit.concurrent -> 1000L
                host.starts.size >= limit.perMinute -> 60_000 - (now - host.starts.first())
                else -> 0L
            }
            if (retry > 0) throw HttpFailure(429, ((retry + 999) / 1000).toString(), "CLIENT_BACKOFF")
            host.active++
            host.starts.addLast(now)
            host
        }
        try {
            return chain.proceed(chain.request()).also { response ->
                if (response.code == 429 || response.code == 503) {
                    val now = nowMs()
                    val raw = response.header("Retry-After")
                    val until = raw?.toLongOrNull()?.coerceIn(0, 31_536_000)?.let { now + it * 1000 }
                        ?: raw?.let { runCatching {
                            ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                        }.getOrNull() } ?: (now + 30_000)
                    synchronized(hosts) { host.retryAt = maxOf(host.retryAt, now + 1000, until) }
                }
            }
        } finally { synchronized(hosts) { host.active-- } }
    }

    companion object {
        val DEFAULT_LIMITS = mapOf(
            "api.spotify.com" to Limit(30, 2), "accounts.spotify.com" to Limit(6, 1),
            "open.spotify.com" to Limit(20, 2),
            "apic-appmobile.\u006d\u0075\u0073\u0069\u0078\u006d\u0061\u0074\u0063\u0068.com" to Limit(10, 2), "unison.betterlyrics.org" to Limit(20, 2),
            "lrclib.net" to Limit(30, 2), "music.163.com" to Limit(20, 2),
            "api.lyrics.ovh" to Limit(10, 1), "firestore.googleapis.com" to Limit(120, 4),
            "securetoken.googleapis.com" to Limit(6, 1), "identitytoolkit.googleapis.com" to Limit(6, 1),
        )
    }
}
