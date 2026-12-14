package com.ferrous.music

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class AiRankingTest {
    private fun song(n: Int, service: String="spotify") =
        Track("id:$n","Song $n","Artist $n","Album","https://art.invalid",service,"secret-link",34500)

    @Test fun orderKeepsUnpickedTracksAndLocalSlots() {
        val list = listOf(song(1),song(2,"local"),song(3),song(4))
        assertEquals(listOf(list[3],list[1],list[0],list[2]), AiRanking.merge(list,AiRanking.order("[2,0]",3)))
        assertEquals(listOf(1,0),AiRanking.order("```json\n[1, 0]\n```",2))
    }

    @Test fun invalidRankingCannotAddRemoveOrDuplicateSongs() {
        for (content in listOf("[]","[1,1]","[0,3]","[2.0]","[-1]","text","[1,2] trailing","[true]")) {
            assertTrue(content,runCatching { AiRanking.order(content,3) }.isFailure)
        }
        assertTrue(runCatching { AiRanking.merge(listOf(song(1)),listOf(1)) }.isFailure)
    }

    @Test fun contextIsBoundedAndExcludesPrivateContent() {
        val tracks = listOf(song(100,"local"),song(101,"direct")) + (1..35).map { song(it) }
        val data = AiRanking.input(tracks,tracks.first(),LocalLibrary(tracks,tracks),"Home")
        assertEquals(16,data.getJSONArray("choices").length())
        assertEquals(6,data.getJSONArray("likes").length())
        assertEquals(5,data.getJSONArray("recent").length())
        assertFalse(data.has("current"))
        val request = AiRanking.request("test-model",data).toString()
        for (privateData in listOf("secret-link","https:","100","101","id:","Album")) assertFalse(request.contains(privateData))
    }

    @Test fun providerRoutesAreHttpsOnly() {
        for (provider in AiRanking.providers.dropLast(1)) {
            assertTrue(provider.models.isNotEmpty())
            assertEquals(provider.base,AiRanking.base(provider.base+"/chat/completions"))
        }
        listOf("http://example.org/v1","https://x@y.com","https://host/v1?key=test","https://host/a/../b",
            "https://host/#foo","file:///tmp").forEach { assertTrue(runCatching { AiRanking.base(it) }.isFailure) }
    }

    @Test fun downloadIndexSurvivesRestartAndIgnoresPartialWrites() {
        val dir = Files.createTempDirectory("saved").toFile()
        try {
            for (n in 1..5) {
                val folder = dir.resolve("track$n").apply { mkdir() }
                val file = folder.resolve("track.json")
                file.writeText(if (n==4) "bad" else song(n).toJson().toString())
                file.setLastModified(100000L*n)
                folder.resolve(if (n==3) "audio.part" else "audio").writeText(if (n==5) "" else "ID3-test")
            }
            assertEquals(listOf(song(2),song(1)),OfflineAudio.savedTracks(dir))
            dir.resolve("track2/audio").delete()
            assertEquals(listOf(song(1)),OfflineAudio.savedTracks(dir))
        } finally { dir.deleteRecursively() }
    }
}
