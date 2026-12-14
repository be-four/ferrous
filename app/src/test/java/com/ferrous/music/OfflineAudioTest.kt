package com.ferrous.music

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OfflineAudioTest {
    @Test fun acceptsFullBodyPartialContentResponse() {
        assertEquals(12000L, OfflineAudio.responseLength(206, 12000L, "bytes 0-11999/12000"))
        assertEquals(12000L, OfflineAudio.responseLength(200, 12000L, null))
    }

    @Test fun rejectsIncompleteOrMislabelledRanges() {
        for (range in listOf("bytes 0-99/12000", "bytes 100-11999/12000", "bytes 0-11999/*", null)) {
            val result = runCatching { OfflineAudio.responseLength(206, 12000L, range) }
            assertEquals(IOException::class.java, result.exceptionOrNull()?.javaClass)
        }
        val result = runCatching { OfflineAudio.responseLength(206, 100L, "bytes 0-11999/12000") }
        assertEquals(IOException::class.java, result.exceptionOrNull()?.javaClass)
    }

    @Test fun savesBundledMp3WithoutLosingAnyBytes() {
        val source = File("src/main/assets/audio/ember.mp3").readBytes()
        val dir = Files.createTempDirectory("ferrous-audio-test").toFile()
        try {
            val file = dir.resolve("audio.part")
            assertEquals(source.size.toLong(), OfflineAudio.write(source.inputStream(), file))
            assertArrayEquals(source, file.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun refusesHtmlFromAProviderBeforeWriting() {
        val dir = Files.createTempDirectory("ferrous-audio-test").toFile()
        try {
            val file = dir.resolve("audio.part")
            val result = runCatching { OfflineAudio.write("<html>Forbidden</html>".byteInputStream(), file) }
            assertEquals(IOException::class.java, result.exceptionOrNull()?.javaClass)
            assertFalse(file.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
