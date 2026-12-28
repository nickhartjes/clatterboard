package io.github.nickhartjes.clatterboard.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "Clatterboard/1.0")
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode} from ${c.url.host}")
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun text(url: String): String = String(get(url), Charsets.UTF_8)

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/**
 * Remembers the last answer of a source. Within [ttlMs] it is served as is; after that it is
 * refreshed. If refreshing fails the old answer survives until [staleMs], after which the failure
 * is reported, so the board never passes off old data as live.
 */
class Cached<K, V>(
    private val ttlMs: Long,
    private val staleMs: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val load: suspend (K) -> V,
) {
    private val mutex = Mutex()
    private var key: K? = null
    private var value: V? = null
    private var loadedAt = 0L
    private var failure: Exception? = null
    private var failedAt = 0L

    suspend fun get(k: K): V = mutex.withLock {
        val now = clock()
        if (key != k) {
            key = k
            value = null
            failure = null
        }
        val have = value
        if (have != null && now - loadedAt < ttlMs) return have
        val recent = failure?.takeIf { now - failedAt < RETRY_MS }
        if (recent == null) {
            try {
                return load(k).also {
                    value = it
                    loadedAt = clock()
                    failure = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                failedAt = clock()
            }
        }
        if (have != null && now - loadedAt < staleMs) return have
        throw failure!!
    }

    private companion object {
        const val RETRY_MS = 20_000L
    }
}
