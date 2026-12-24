package io.github.artcraftandroid.capcraft.engine

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

/**
 * What the phone's H.264 encoder can do, from Android's codec list: the encoder the engine gets is
 * the first one listed for `video/avc` (FFmpeg's `h264_mediacodec` asks for it by type), so its
 * limits are the ones that hold. Without them a size, rate or bitrate past the encoder's was only
 * found out as "Generic error in an external library", or an encoder that took a few frames and
 * went silent (the emulator's software encoder: 2048 px, 1080p at 30 fps at most, 12 Mbps).
 */
object EncoderCaps {
    data class Limits(val name: String, private val caps: MediaCodecInfo.VideoCapabilities) {
        /** The most the encoder takes, kbps. */
        val maxKbps: Int get() = caps.bitrateRange.upper / 1000

        /** Whether it encodes `width` by `height` at `fps`, either way round. */
        fun supports(width: Int, height: Int, fps: Int): Boolean = runCatching {
            caps.areSizeAndRateSupported(width, height, fps.toDouble()) ||
                caps.areSizeAndRateSupported(height, width, fps.toDouble())
        }.getOrDefault(true)

        /** The largest of `rates` it encodes at this size, or null. */
        fun bestRate(width: Int, height: Int, rates: List<Int>): Int? =
            rates.sortedDescending().firstOrNull { supports(width, height, it) }
    }

    @Volatile private var cached: Limits? = null
    @Volatile private var looked = false

    /** The H.264 encoder's limits, or null when the list says nothing usable. */
    fun avc(): Limits? {
        if (looked) return cached
        cached = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { it.isEncoder && it.supportedTypes.any { type -> type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } }
                ?.let { info ->
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities?.let { Limits(info.name, it) }
                }
        }.getOrNull()
        looked = true
        cached?.let { android.util.Log.i("CapCraft", "export: H.264 encoder ${it.name}, up to ${it.maxKbps} kbps") }
        return cached
    }
}
