package com.ferrous.music

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudContractTest {
    private val now = Instant.parse("2026-12-12T12:00:00Z")
    private val id = "f5bf4781-cc1f-4e51-b315-8db354bce9ee"
    private val track = Track("sp:sample", "Song", "Artist", "", "", "spotify", "https://example.test/private/signed", 40_000)

    @Test fun eventMatchesFastApiSchemaAndNeverIncludesSourceUrl() {
        val event = CloudContract.event(id, track, "finish", 45_000, 40_000, now)!!
        assertEquals(id, event.getString("event_id"))
        assertEquals("playback_completed", event.getString("kind"))
        assertEquals(now.epochSecond, event.getLong("occurred_at"))
        assertEquals("sp:sample", event.getJSONObject("track").getString("track_id"))
        assertFalse(event.toString().contains("example.test"))
        assertNull(CloudContract.event(id, track, "replay", 0, 40_000, now))
        assertNull(CloudContract.event(id, track.copy(provider = "local"), "finish", 1000, 40000, now))
        assertNull(CloudContract.event("not-a-uuid", track, "finish", 1000, 40000, now))
    }

    @Test fun privatePresenceDoesNotExposeTheSong() {
        val privateBeat = CloudContract.heartbeat(42, track, "playing", false)
        assertEquals("playing", privateBeat.getString("state"))
        assertEquals("private", privateBeat.getJSONObject("track").getString("track_id"))
        assertFalse(privateBeat.toString().contains("Song"))
        assertEquals(42, privateBeat.getInt("sequence"))
        assertEquals("Song", CloudContract.heartbeat(43, track, "playing", true).getJSONObject("track").getString("title"))
        assertFalse(CloudContract.heartbeat(44, null, "playing", true).has("track"))
        assertFalse(CloudContract.heartbeat(45, track, "paused", true).has("track"))
    }

    @Test fun announcementsRespectSchedulePriorityAndLocalDismissal() {
        fun item(id: String, start: Long, end: Long, priority: Int) = JSONObject().put("id", id).put("starts_at", start).put("ends_at", end).put("priority", priority).put("enabled", true)
        val data = JSONArray().put(item("low",0,100,1)).put(item("high",0,100,9)).put(item("expired",0,20,100)).put(item("future",60,100,100)).put(item("dismissed",0,100,100))
        val feed = CloudContract.activeAnnouncements(data, 50, setOf("dismissed"))
        assertEquals(2, feed.length())
        assertEquals("high", feed.getJSONObject(0).getString("id"))
        assertEquals("low", feed.getJSONObject(1).getString("id"))
    }

    @Test fun editedRichCampaignIsNotHiddenByOldDismissal() {
        val plain=JSONObject().put("id","original").put("title","Hello").put("starts_at",0).put("ends_at",100)
        val rich=JSONObject(plain.toString()).put("title","Discover your next sound").put("image_url","https://store.public.blob.vercel-storage.com/poster.png")
        assertEquals(0, CloudContract.activeAnnouncements(JSONArray().put(plain),50,setOf("original")).length())
        assertEquals(1, CloudContract.activeAnnouncements(JSONArray().put(rich),50,setOf("original")).length())
        val dismissed=setOf(CloudContract.campaignRevision(rich))
        assertEquals(0,CloudContract.activeAnnouncements(JSONArray().put(rich),50,dismissed).length())
        val updated=JSONObject(rich.toString()).put("image_url","https://store.public.blob.vercel-storage.com/new.png")
        assertEquals(1,CloudContract.activeAnnouncements(JSONArray().put(updated),50,dismissed).length())
        assertEquals(0,CloudContract.activeAnnouncements(JSONArray().put(rich),100,dismissed).length())
    }
    @Test fun campaignArtworkAndPlacementAreRestricted() {
        assertTrue(CloudContract.campaignArtwork("https://i.scdn.co/image/test"))
        assertTrue(CloudContract.campaignArtwork("https://store.public.blob.vercel-storage.com/art.webp"))
        assertFalse(CloudContract.campaignArtwork("https://i.scdn.co.example.com/art"))
        assertFalse(CloudContract.campaignArtwork("http://i.scdn.co/art"))
        assertFalse(CloudContract.campaignArtwork("https://i.scdn.co:8443/art"))
        assertTrue(CloudContract.campaignPlacement(JSONObject(), "home"))
        assertFalse(CloudContract.campaignPlacement(JSONObject().put("placement","home"), "startup"))
    }
    @Test fun trendingChartsAreBoundedAndParsedWithoutPersonalData() {
        val tracks = JSONArray()
        repeat(12) { tracks.put(JSONObject().put("title","Song $it").put("artist","Artist").put("starts",12-it)) }
        val data = JSONObject().put("window","week").put("metric","playback_started").put("timezone","UTC")
            .put("from_date","2026-12-08").put("through_date","2026-12-14").put("tracks",tracks)
            .put("artists",JSONArray().put(JSONObject().put("name","Artist").put("starts",8)))
        val chart = CloudContract.trending(data,"week")
        assertEquals(10,chart.tracks.size)
        assertEquals("Song 0",chart.tracks.first().title)
        assertEquals(8L,chart.artists.first().starts)
        assertTrue(runCatching { CloudContract.trending(data,"month") }.isFailure)
        assertTrue(CloudContract.trending(data.put("tracks",JSONArray()),"week").tracks.isEmpty())
    }
    @Test fun linksAreHttpsAndUpdatesUseOfficialReleasePath() {
        assertFalse(CloudContract.httpsLink("javascript:alert(1)"))
        assertFalse(CloudContract.httpsLink("https://user@example.org/path"))
        assertFalse(CloudContract.updateLink("https://github.com/another/app/releases/latest"))
        assertTrue(CloudContract.updateLink("https://github.com/be-four/ferrous/releases/latest"))
    }
}
