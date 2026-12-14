package com.ferrous.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal object SessionStore {
    private val batches = linkedMapOf<String,List<Track>>()
    @Synchronized fun put(tracks: List<Track>): String {
        if (batches.size >= 4) batches.remove(batches.keys.first())
        return UUID.randomUUID().toString().also { batches[it] = tracks.toList() }
    }
    @Synchronized fun take(id: String) = batches.remove(id).orEmpty()
    data class Snapshot(val track: Track,val queue: List<Track>,val mode: PlayMode,val anchor: Track?,val position: Long) {
        fun encode() = JSONObject().put("song",track.toJson()).put("queue",JSONArray(queue.map(Track::toJson)))
            .put("mode",mode.id).put("anchor",anchor?.toJson()).put("position",position).toString()
    }
    fun decode(raw: String) = runCatching {
        val j = JSONObject(raw)
        Snapshot(Track.fromJson(j.getJSONObject("song")), Track.list(j.optJSONArray("queue")),
            PlayMode.fromId(j.optString("mode")),j.optJSONObject("anchor")?.let(Track::fromJson),j.optLong("position").coerceAtLeast(0))
    }.getOrNull()
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    fun save(app: Context, snap: Snapshot) {
        writer.execute { app.getSharedPreferences("resume",0).edit().putString("session",snap.encode()).apply() }
    }
    fun read(app: Context) = decode(app.getSharedPreferences("resume",0).getString("session","").orEmpty())
}
