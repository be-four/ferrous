package com.ferrous.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLyricsTest {
    @Test fun multipleTimestampsAndOffsetAreOrdered() {
        val result = TrackLyrics.parse(
            "[ar:Artist]\n[offset:-100]\n[01:03.5]Later\n[00:01.2][00:02.03]Repeat\n[00:00.05]First",
            "Imported lyrics"
        )
        assertTrue(result.timed)
        assertEquals(listOf(0L, 1100L, 1930L, 63400L), result.lines.map { it.timeMs })
        assertEquals(listOf("First", "Repeat", "Repeat", "Later"), result.lines.map { it.words })
    }

    @Test fun plainTextAndAttributionArePreserved() {
        val result = TrackLyrics.parse(" First line \n\nSecond line", "Provider")
        assertFalse(result.timed)
        assertEquals(listOf("First line", "Second line"), result.lines.map { it.words })
        assertEquals("Provider", result.source)
    }
}
