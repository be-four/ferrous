package com.ferrous.music

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

internal fun forCacheLifetime(urls: List<String>, wallClockMs: Long): Long =
    urls.mapNotNull { url ->
        val query = runCatching { java.net.URI(url).rawQuery }.getOrNull()
        query?.split('&')?.firstNotNullOfOrNull { part ->
            part.takeIf { it.startsWith("expire=") }?.substringAfter('=')?.toLongOrNull()
        }?.takeIf { it in 1..4_102_444_800L }?.let { it * 1000 - wallClockMs - 30_000 }
    }.minOrNull() ?: Long.MAX_VALUE

internal class StreamCache<V>(
    private val now: () -> Long,
    private val ttlMs: Long = 360_000,
    private val capacity: Int = 12,
    private val remainingMs: (V) -> Long = { Long.MAX_VALUE }
) {
    private data class Entry<V>(val result: CompletableFuture<V>, var expiresAt: Long = Long.MAX_VALUE)
    private val entries = LinkedHashMap<String, Entry<V>>(16, .75f, true)

    fun get(key: String, load: () -> V): V {
        val (entry, owner) = synchronized(entries) {
            val current = entries[key]
            if (current != null && current.expiresAt > now()) current to false
            else Entry(CompletableFuture<V>()).also { entries[key] = it } to true
        }
        if (!owner) {
            try {
                return entry.result.get()
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            }
        }
        try {
            val resolved = load()
            synchronized(entries) {
                entry.expiresAt = now() + minOf(ttlMs, remainingMs(resolved)).coerceAtLeast(0)
                while (entries.size > capacity) {
                    val oldest = entries.entries.firstOrNull { it.value.expiresAt != Long.MAX_VALUE } ?: break
                    entries.remove(oldest.key)
                }
            }
            entry.result.complete(resolved)
            return resolved
        } catch (error: Throwable) {
            synchronized(entries) { if (entries[key] === entry) entries.remove(key) }
            entry.result.completeExceptionally(error)
            throw error
        }
    }

    fun invalidate(key: String) {
        synchronized(entries) { entries.remove(key) }
    }
}
