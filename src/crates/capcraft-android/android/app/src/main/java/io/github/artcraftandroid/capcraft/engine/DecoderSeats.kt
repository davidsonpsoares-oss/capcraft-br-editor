package io.github.artcraftandroid.capcraft.engine

/**
 * The decoder sessions the phone's codec list says its chip has.
 *
 * The question moved to [DeviceCapabilities], which asks the list once and keeps the rest of the
 * report too; this name stays for callers that only need the seat count. The answer is the smaller
 * of what the chip's H.264 and HEVC decoders each report - a 4K timeline mixed of both must not
 * take seats one kind cannot give - and zero when nothing usable is reported, which keeps the
 * engine's built-in default.
 */
object DecoderSeats {
    fun reported(): Int = DeviceCapabilities.reportedInstances()
}
