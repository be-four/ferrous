package com.ferrous.music

import android.content.Context
import android.media.MediaRouter
import android.media.MediaRouter2
import android.media.MediaRoute2Info
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi

internal data class EqBands(val centers: List<Int>, val low: Int, val high: Int, val bassSupported: Boolean)
internal data class AudioDetails(
    val codec: String, val bitrate: Int, val sampleRate: Int, val channels: Int, val peak: Boolean
) {
    val summary: String get() = if (bitrate > 0) {
        "$codec · ${(bitrate + 500) / 1000} kbps${if (peak) " peak" else ""}"
    } else codec

    companion object {
        @UnstableApi
        fun from(format: Format, measuredBitrate: Int): AudioDetails {
            val codec = when (format.sampleMimeType) {
                "audio/mp4a-latm" -> "AAC"
                "audio/opus" -> "Opus"
                "audio/mpeg" -> "MP3"
                "audio/flac" -> "FLAC"
                "audio/raw" -> "PCM"
                "audio/vorbis" -> "Vorbis"
                "audio/alac" -> "ALAC"
                "audio/ac3" -> "AC-3"
                "audio/eac3" -> "E-AC-3"
                "audio/amr-wb" -> "AMR-WB"
                else -> format.sampleMimeType?.substringAfter('/')?.uppercase() ?: "Audio"
            }
            val average = format.averageBitrate.takeIf { it > 0 } ?: measuredBitrate
            return AudioDetails(codec, if (average > 0) average else format.peakBitrate,
                format.sampleRate, format.channelCount, average <= 0 && format.peakBitrate > 0)
        }
    }
}

internal class AudioEffects(private val settings: Preferences) {
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null
    private var session = 0

    fun attach(id: Int): EqBands? {
        if (id <= 0) return null
        if (session != id) {
            release()
            session = id
            equalizer = runCatching { Equalizer(0, id) }.getOrNull()
            bass = runCatching { BassBoost(0, id) }.getOrNull()
        }
        apply()
        val eq = equalizer ?: return null
        return runCatching {
            if (!eq.hasControl()) return null
            val limits = eq.bandLevelRange
            EqBands(List(eq.numberOfBands.toInt()) { eq.getCenterFreq(it.toShort()) / 1000 },
                limits[0].toInt(), limits[1].toInt(), bass?.strengthSupported == true)
        }.getOrNull()
    }

    fun apply() {
        val on = settings.enabled("eq")
        val preset = settings.value("eq_preset", "Flat")
        equalizer?.let { eq ->
            runCatching {
                val range = eq.bandLevelRange
                for (i in 0 until eq.numberOfBands.toInt()) {
                    val stored = settings.value("eq_band_$i", "0").toIntOrNull() ?: 0
                    val level = if (preset == "Custom") stored else presetGain(preset, eq.getCenterFreq(i.toShort()) / 1000)
                    eq.setBandLevel(i.toShort(), level.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
                eq.enabled = on
            }
        }
        bass?.let { effect ->
            runCatching {
                val strength = (settings.value("bass", "0").toIntOrNull() ?: 0).coerceIn(0, 1000)
                if (effect.strengthSupported) effect.setStrength(strength.toShort())
                effect.enabled = on && strength > 0 && effect.strengthSupported
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bass?.release() }
        equalizer = null
        bass = null
        session = 0
    }
}

internal fun presetGain(name: String, frequency: Int): Int = when (name) {
    "Warm" -> if (frequency < 280) 250 else if (frequency > 6000) -150 else 0
    "Vocal" -> if (frequency in 300..3500) 300 else if (frequency < 150) -200 else 0
    "Bass" -> if (frequency < 230) 450 else if (frequency < 850) 100 else 0
    "Treble" -> if (frequency > 4500) 300 else if (frequency > 1500) 100 else 0
    else -> 0
}

internal fun audioOutput(context: Context): String {
    if (Build.VERSION.SDK_INT >= 30) {
        val names = runCatching {
            MediaRouter2.getInstance(context).systemController.selectedRoutes.map { route ->
                val name = route.name.toString()
                if (Build.VERSION.SDK_INT < 34) return@map name
                when (route.type) {
                    MediaRoute2Info.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
                    MediaRoute2Info.TYPE_BLUETOOTH_A2DP -> if (name.contains("Bluetooth", true)) name else "Bluetooth · $name"
                    MediaRoute2Info.TYPE_WIRED_HEADPHONES, MediaRoute2Info.TYPE_WIRED_HEADSET -> "Wired headphones"
                    MediaRoute2Info.TYPE_USB_DEVICE, MediaRoute2Info.TYPE_USB_HEADSET -> "USB audio · $name"
                    else -> name
                }
            }
        }.getOrDefault(emptyList()).filter(String::isNotBlank)
        if (names.isNotEmpty()) return names.joinToString(", ")
    }
    @Suppress("DEPRECATION")
    val route = runCatching {
        (context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter)
            .getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO).getName(context).toString()
    }.getOrNull()
    return route?.takeIf { it.isNotBlank() } ?: "Device audio"
}
