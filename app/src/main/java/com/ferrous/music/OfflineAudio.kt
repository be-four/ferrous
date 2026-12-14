package com.ferrous.music

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

internal object OfflineAudio {
    fun savedTracks(root: File): List<Track> =
        root.listFiles().orEmpty().mapNotNull { folder ->
            val file = folder.resolve("track.json")
            if (!file.isFile || !folder.resolve("audio").let { it.isFile && it.length() > 0 }) null
            else runCatching { file.lastModified() to Track.fromJson(JSONObject(file.readText())) }.getOrNull()
        }.sortedByDescending { it.first }.map { it.second }

    /** Some HTTPS audio servers reply with a full-body range even without a Range request. */
    fun responseLength(status: Int, length: Long, range: String?): Long {
        if (status == 200) return length
        if (status != 206) throw IOException("Audio request returned HTTP $status")
        val parts = range?.let { Regex("bytes 0-([0-9]+)/([0-9]+)").matchEntire(it) }
            ?: throw IOException("Incomplete audio file")
        val end = parts.groupValues[1].toLongOrNull()
        val total = parts.groupValues[2].toLongOrNull()
        if (end == null || total == null || total <= 0 || end != total - 1 || (length >= 0 && length != total)) {
            throw IOException("Incomplete audio file")
        }
        return total
    }

    fun write(input: InputStream, file: File, tick: (Long) -> Unit = {}): Long {
        val buffer = ByteArray(65_536)
        val stream = input.buffered()
        stream.mark(16)
        val head = ByteArray(16)
        var length = 0
        while (length < head.size) {
            val read = stream.read(head, length, head.size - length)
            if (read == -1) break
            length += read
        }
        if (length < 4 || !hasAudioHeader(head)) throw IOException("Source is not a supported audio file")
        stream.reset()
        var written = 0L
        file.outputStream().buffered().use { out ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                written += read
                tick(written)
                if (written > maxBytes) throw IOException("Audio is too large")
                out.write(buffer, 0, read)
            }
        }
        return written
    }

    private fun hasAudioHeader(header: ByteArray): Boolean {
        val text = header.toString(Charsets.ISO_8859_1)
        return text.startsWith("ID3") || text.startsWith("OggS") || text.startsWith("fLaC") ||
            text.startsWith("RIFF") && text.substring(8, 12) == "WAVE" ||
            text.startsWith("FORM") && text.substring(8, 12) in setOf("AIFF", "AIFC") ||
            text.substring(4, 8) == "ftyp" || text.startsWith("\u001aE\u00df\u00a3") ||
            header[0].toInt() and 255 == 255 && header[1].toInt() and 224 == 224
    }

    const val maxBytes = 200L * 1024 * 1024
}
