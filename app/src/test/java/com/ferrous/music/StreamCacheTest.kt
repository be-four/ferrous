package com.ferrous.music

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamCacheTest {
    @Test fun expiresBeforeTheShortestProviderUrl() {
        val urls = listOf("https://source.test/audio?expire=200", "https://source.test/audio?expire=180")
        assertEquals(50_000L, forCacheLifetime(urls, 100_000L))
        var elapsed = 100L
        val cache = StreamCache<String>({ elapsed }, remainingMs = { forCacheLifetime(urls, 100_000L) })
        assertEquals("first", cache.get("track") { "first" })
        elapsed += 49_999
        assertEquals("first", cache.get("track") { "unexpected" })
        elapsed++
        assertEquals("new", cache.get("track") { "new" })
    }

    @Test fun errorsAreNotCachedAsAPlayableSource() {
        val cache = StreamCache<String>({ 0L })
        runCatching { cache.get("track") { throw IllegalStateException() } }
        assertEquals("recovered", cache.get("track") { "recovered" })
        cache.invalidate("track")
        assertEquals("fresh", cache.get("track") { "fresh" })
    }
}
