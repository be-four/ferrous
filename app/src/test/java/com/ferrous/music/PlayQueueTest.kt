package com.ferrous.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PlayQueueTest {
    @Test fun startsAtChosenTrackAndKeepsRemainingAlbumOrder() {
        val queue = PlayQueue<String> { it }
        queue.replace(listOf("one", "two", "three", "four"))
        assertEquals("two", queue.startAt(1))
        assertEquals("three", queue.takeNext())
        assertEquals("four", queue.takeNext())
        assertNull(queue.takeNext())
    }

    @Test fun movesPicksAndRemovalsKeepQueueInVisibleOrder() {
        val queue = PlayQueue<String> { it }
        queue.replace(listOf("two", "three", "four"))
        queue.add("four", first = true)
        queue.move("three", -1)
        queue.remove("two")
        queue.add("five")
        queue.add("five")
        assertEquals(listOf("four", "three", "five"), queue.entries)
        assertNull(queue.startAt(10))
    }

    @Test fun signedStreamCacheExpiresAndDoesNotKeepFailures() {
        var now = 10L
        val cache = StreamCache<String>({ now }, ttlMs = 50)
        assertEquals("source", cache.get("a") { "source" })
        assertEquals("source", cache.get("a") { error("Fetched a valid cached source") })
        now = 60L
        assertEquals("updated", cache.get("a") { "updated" })
        assertFalse(runCatching { cache.get("b") { error("Provider timed out") } }.isSuccess)
        assertEquals("retry", cache.get("b") { "retry" })
    }

    @Test fun clickCanShareAnAlreadyRunningPrefetch() {
        val executor = Executors.newFixedThreadPool(2)
        val cache = StreamCache<String>({ 0L })
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        try {
            val warm = executor.submit<String> {
                cache.get("a") { started.countDown(); finish.await(5, TimeUnit.SECONDS); "descriptor" }
            }
            check(started.await(5, TimeUnit.SECONDS))
            val tap = executor.submit<String> { cache.get("a") { error("Duplicate extraction") } }
            finish.countDown()
            assertEquals("descriptor", warm.get(5, TimeUnit.SECONDS))
            assertEquals("descriptor", tap.get(5, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }
}
