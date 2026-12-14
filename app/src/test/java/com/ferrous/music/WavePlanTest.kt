package com.ferrous.music

import org.junit.Assert.*
import org.junit.Test

class WavePlanTest {
    @Test fun albumPrimesHeadsThenCompletesInOrder() {
        val plan = WavePlan.steps((1..10).toList(),true)
        assertEquals(listOf(1,2,3),plan.filterNot { it.full }.map { it.track })
        assertEquals((1..10).toList(),plan.filter { it.full }.map { it.track })
        assertEquals(13,WavePlan.steps((1..1000).toList(),true).size)
    }
    @Test fun meteredWindowAndShortTracksAreBounded() {
        assertEquals(listOf(WaveStep("first",false)), WavePlan.steps(listOf("first","second"),false))
        assertEquals(512L*1024, WavePlan.length(10_000_000,false))
        assertEquals(900L, WavePlan.length(900,false))
        assertEquals(512L*1024, WavePlan.length(0,true))
        assertEquals(10_000_000L, WavePlan.length(10_000_000,true))
    }
    @Test fun shuffleConsumesPreparedTrackAndSurvivesChanges() {
        val q = PlayQueue<Int> { it.toString() }
        q.replace((1..150).toList())
        repeat(100) {
            val predicted = q.forecast(true).first()
            assertEquals(predicted,q.forecast(true).first())
            assertEquals(predicted,q.takeNext(true))
        }
        q.remove(q.forecast(true).first().toString())
        assertEquals(q.forecast(true).first(),q.takeNext(true))
        q.replace(emptyList())
        assertNull(q.takeNext(true))
    }
    @Test fun priorityEditsChangeTheForecast() {
        val q = PlayQueue<String> { it }
        q.replace(listOf("1","2","3"))
        q.add("3",true)
        assertEquals("3", q.forecast(false).first())
        q.move("1",-1)
        assertEquals("1", q.forecast(false).first())
        assertEquals("1",q.takeNext())
    }
    @Test fun explicitPlayNextWinsOverShuffle() {
        val q = PlayQueue<String> { it }
        q.replace(listOf("a","b","c"))
        q.forecast(true)
        q.add("c", first=true)
        q.add("d")
        assertEquals("c",q.forecast(true).first())
        assertEquals("c",q.takeNext(true))
        assertEquals(listOf("a","b","d"),q.entries)
    }
}
