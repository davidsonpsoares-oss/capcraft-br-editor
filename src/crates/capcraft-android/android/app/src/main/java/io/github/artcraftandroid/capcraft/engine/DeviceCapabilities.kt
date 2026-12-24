package io.github.artcraftandroid.capcraft.engine

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

/**
 * What this phone's decoders and memory actually are, asked once at start.
 *
 * The shape follows snapPlayer's `DeviceCapabilityProbe` (Apache-2.0): a lean candidate per codec,
 * a live report, and capability questions answered by the platform's own list rather than by a
 * chip's marketing name. CapCraft keeps its software fallback - an editor must open files a vendor
 * decoder refuses - so this only tells the engine where the chip is worth trying, how wide a
 * picture it takes, and how many sessions it has; the choice stays with `concat_media::hardware`.
 *
 * The size a codec reports is an upper rectangle, not a guarantee: Android also refuses some
 * shapes inside it. The engine still handles a refusal by falling back to software.
 */
object DeviceCapabilities {

    /** Whose name a codec carries. A label for diagnostics, never a capability. */
    enum class VendorFamily { QUALCOMM, MEDIATEK, EXYNOS, GOOGLE_SOFTWARE, UNKNOWN }

    /** A decoder as the platform lists it, reduced to what choosing one needs. */
    data class CodecCandidate(
        val name: String,
        val mime: String,
        val hardware: Boolean,
        val softwareOnly: Boolean,
        val vendor: Boolean,
        val family: VendorFamily,
        val maxWidth: Int,
        val maxHeight: Int,
        val instances: Int,
        val main10: Boolean = false,
        val p010: Boolean = false,
        val fourK60: Boolean = false,
    ) {
        /** Whether this is a vendor chip decoder, as opposed to an AOSP software one. */
        val onChip: Boolean get() = hardware && !softwareOnly && family != VendorFamily.GOOGLE_SOFTWARE
    }

    /** A picture size; `0 x 0` when the list said nothing. */
    data class Size(val width: Int, val height: Int) {
        val known: Boolean get() = width > 0 && height > 0
    }

    /** The largest picture each MediaCodec wrapper's chip decoder takes. */
    data class Limits(
        val avc: Size,
        val hevc: Size,
        val av1: Size,
        val vp9: Size,
    )

    /** Everything the engine is told about the phone at start. */
    data class Report(
        val sdk: Int,
        val model: String,
        val manufacturer: String,
        val soc: String,
        val lowRam: Boolean,
        val memoryClassMb: Int,
        val totalMemMb: Long,
        val availMemMb: Long,
        val lowMemory: Boolean,
        val instances: Int,
        val limits: Limits,
        val videoDecoders: List<CodecCandidate>,
        val fourK60: Boolean,
        val profile: Profile,
        val budget: Budget,
        val notes: List<String>,
    )

    /** How much of the machine the engine plans for: the smallest class that fits it. */
    enum class Profile { LIGHT, NORMAL, STRONG }

    /** What a profile allows: reader seats, decode-ahead frames and the frame cache, MiB. */
    data class Budget(val profile: Profile, val readers: Int, val prefetch: Int, val cacheMb: Int) {
        companion object {
            val LIGHT = Budget(Profile.LIGHT, 2, 2, 96)
            val NORMAL = Budget(Profile.NORMAL, 3, 4, 160)
            val STRONG = Budget(Profile.STRONG, 4, 6, 224)
        }
    }

    /**
     * The class the numbers support: a low-RAM phone, a system short of memory or a probe with
     * missing essentials is Light; a phone sold with 8 GB or more and proven 4K60 is Strong; the rest is Normal.
     * No model name is ever consulted.
     */
    fun profileOf(
        totalMemMb: Long,
        lowRam: Boolean,
        lowMemory: Boolean,
        essentialKnown: Boolean,
        fourK60: Boolean,
    ): Profile = when {
        !essentialKnown || lowRam || lowMemory || totalMemMb <= 4096 -> Profile.LIGHT
        totalMemMb >= STRONG_MB && fourK60 -> Profile.STRONG
        else -> Profile.NORMAL
    }

    /** The budget a profile carries. */
    fun budgetOf(profile: Profile): Budget = when (profile) {
        Profile.LIGHT -> Budget.LIGHT
        Profile.NORMAL -> Budget.NORMAL
        Profile.STRONG -> Budget.STRONG
    }

    /**
     * The live level under pressure: down at once when memory or heat presses, and back one
     * level only after six consecutive two-second readings in better conditions.
     */
    class Governor(private val lowest: Int = 0, private val highest: Int = 2, start: Int = highest) {
        var level: Int = start.coerceIn(lowest, highest)
            private set
        private var good = 0

        /** The system pressed: straight down one level, or to the floor when severe. */
        fun pressure(severe: Boolean) {
            level = if (severe) lowest else (level - 1).coerceAtLeast(lowest)
            good = 0
        }

        /** One two-second reading; returns the new level when six good ones recovered one. */
        fun sample(better: Boolean): Int? {
            if (!better) {
                good = 0
                return null
            }
            good++
            if (good < 6 || level >= highest) return null
            good = 0
            level++
            return level
        }
    }

    private const val AVC = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
    private const val AV1 = "video/av01"
    private const val VP9 = "video/x-vnd.on2.vp9"

    /** The video decoders this engine can ever open through FFmpeg's MediaCodec wrappers. */
    private val VIDEO_MIMES = listOf(AVC, HEVC, AV1, VP9)

    /** The sessions the chip's own H.264 and HEVC decoders report, the smaller of the two. */
    fun mimeCeilings(candidates: List<CodecCandidate>, readers: Int): List<Int> = VIDEO_MIMES.map { mime ->
        candidates.filter { it.onChip && it.mime.equals(mime, true) }
            .minOfOrNull { it.instances.coerceIn(1, readers) } ?: 1
    }

    fun reportedInstances(): Int = instancesOf(codecInfos())

    /** Asks the platform, its memory service and the codec list once; see [Report]. */
    fun probe(context: Context): Report {
        val codecs = codecInfos()
        val candidates = VIDEO_MIMES.flatMap { mime ->
            codecs
                .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(mime, true) } }
                .map { info -> candidate(info, mime) }
        }
        val chip = candidates.filter { it.onChip }
        val activity = context.applicationContext
            .getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memory = ActivityManager.MemoryInfo().also { activity?.getMemoryInfo(it) }
        val sdk = Build.VERSION.SDK_INT
        val soc = if (sdk >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.HARDWARE
        val limits = Limits(
            avc = limitFor(chip, AVC),
            hevc = limitFor(chip, HEVC),
            av1 = limitFor(chip, AV1),
            vp9 = limitFor(chip, VP9),
        )
        val lowRam = activity?.isLowRamDevice == true
        val totalMemMb = memory.totalMem / MEBIBYTE
        val fourK60 = candidates.any { it.onChip && it.fourK60 }
        // A codec list that said nothing, or a chip decoder with no usable rectangle, is a probe
        // with missing essentials: the plan falls back to the lightest profile.
        val essentials = codecs.isNotEmpty() && limits.avc.known
        val profile = profileOf(totalMemMb, lowRam, memory.lowMemory, essentials, fourK60)
        return Report(
            sdk = sdk,
            model = Build.MODEL.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            soc = soc.orEmpty(),
            lowRam = lowRam,
            memoryClassMb = activity?.memoryClass ?: 0,
            totalMemMb = totalMemMb,
            availMemMb = memory.availMem / MEBIBYTE,
            lowMemory = memory.lowMemory,
            instances = instancesOf(codecs),
            limits = limits,
            videoDecoders = candidates,
            fourK60 = fourK60,
            profile = profile,
            budget = budgetOf(profile),
            notes = notes(chip),
        )
    }

    /** One line for logcat: what the engine was told, in the order it matters. */
    fun summary(report: Report): String = buildString {
        append("device: ")
        append(report.model.ifBlank { "unknown" })
        if (report.soc.isNotBlank()) append(" (").append(report.soc).append(')')
        append(", Android ").append(report.sdk)
        append("; RAM ").append(report.totalMemMb).append(" MB, free ").append(report.availMemMb)
        append(" MB, class ").append(report.memoryClassMb).append(" MB")
        append(if (report.lowRam) ", low-RAM" else ", not low-RAM")
        if (report.lowMemory) append(", SYSTEM LOW")
        append("; seats ").append(report.instances)
        append("; profile ").append(report.profile)
        append(' ').append(report.budget.readers).append(" readers, ")
        append(report.budget.prefetch).append(" ahead, ").append(report.budget.cacheMb).append(" MB cache")
        if (report.fourK60) append(", 4K60")
        append("; limits ").append(size(report.limits.avc, "avc"))
        append(' ').append(size(report.limits.hevc, "hevc"))
        append(' ').append(size(report.limits.av1, "av1"))
        append(' ').append(size(report.limits.vp9, "vp9"))
        val chip = report.videoDecoders.filter { it.onChip }.map { it.name }.distinct()
        if (chip.isNotEmpty()) append("; chip ").append(chip.joinToString(","))
        report.notes.forEach { append("; ").append(it) }
    }

    /** The vendor family a codec name belongs to. Pure, so it can be tested on the JVM. */
    fun familyOf(name: String): VendorFamily {
        val n = name.lowercase()
        return when {
            n.contains("qti") || n.contains("qcom") || n.contains("qualcomm") -> VendorFamily.QUALCOMM
            n.contains("mtk") || n.contains("mediatek") || n.startsWith("c2.mtk") -> VendorFamily.MEDIATEK
            n.contains("exynos") || n.contains("hisi") || n.contains("c2.sec") -> VendorFamily.EXYNOS
            isGoogleAosp(n) -> VendorFamily.GOOGLE_SOFTWARE
            else -> VendorFamily.UNKNOWN
        }
    }

    /** Whether a name is one of Android's own software codecs. */
    fun isGoogleAosp(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("c2.android.") ||
            n.startsWith("omx.google.") ||
            n.startsWith("c2.google.")
    }

    private fun codecInfos(): Array<MediaCodecInfo> = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    }.getOrDefault(emptyArray<MediaCodecInfo>())

    // The old seat answer, exception for exception: one unusable count
    // leaves the engine its default, as it always did.
    private fun instancesOf(codecs: Array<MediaCodecInfo>): Int = runCatching {
        val chip = hardwareDecoders(codecs)
        minOf(mostInstances(chip, AVC), mostInstances(chip, HEVC))
    }.getOrDefault(0)

    private fun candidate(info: MediaCodecInfo, mime: String): CodecCandidate {
        val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
        val video = caps?.videoCapabilities
        // A profile announced is not a buffer proven: these are collected, and only the size and
        // frame-rate coverage the platform itself answers for counts as proven 4K60.
        val main10 = mime.equals(HEVC, true) && runCatching {
            caps?.profileLevels?.any {
                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
            } == true
        }.getOrDefault(false)
        val fourK60 = runCatching {
            video != null && video.isSizeSupported(3840, 2160) &&
                (video.getSupportedFrameRatesFor(3840, 2160)?.upper ?: 0.0) >= 60.0
        }.getOrDefault(false)
        // COLOR_FormatYUVP010's platform value: the field is not in every SDK's stubs.
        val p010 = runCatching { caps?.colorFormats?.contains(54) == true }.getOrDefault(false)
        return CodecCandidate(
            name = info.name,
            mime = mime,
            hardware = info.isHardwareAccelerated,
            softwareOnly = info.isSoftwareOnly,
            vendor = info.isVendor,
            family = familyOf(info.name),
            maxWidth = runCatching { video?.supportedWidths?.upper ?: 0 }.getOrDefault(0),
            maxHeight = runCatching { video?.supportedHeights?.upper ?: 0 }.getOrDefault(0),
            instances = caps?.maxSupportedInstances ?: 0,
            main10 = main10,
            p010 = p010,
            fourK60 = fourK60,
        )
    }

    private fun hardwareDecoders(codecs: Array<MediaCodecInfo>): List<MediaCodecInfo> =
        codecs.filter { !it.isEncoder && it.isHardwareAccelerated }

    private fun mostInstances(chip: List<MediaCodecInfo>, mime: String): Int = chip
        .filter { info -> info.supportedTypes.any { it.equals(mime, true) } }
        .maxOfOrNull { info -> info.getCapabilitiesForType(mime).maxSupportedInstances } ?: 0

    private fun limitFor(chip: List<CodecCandidate>, mime: String): Size {
        val sized = chip.filter {
            it.mime.equals(mime, true) && it.maxWidth > 0 && it.maxHeight > 0
        }
        // One decoder's own rectangle, not the widest of each side: taking
        // the maxima separately could describe a decoder that does not exist.
        val best = sized.maxByOrNull { it.maxWidth.toLong() * it.maxHeight.toLong() }
        return if (best == null) Size(0, 0) else Size(best.maxWidth, best.maxHeight)
    }

    private fun notes(chip: List<CodecCandidate>): List<String> = buildList {
        if (chip.isEmpty()) {
            add("no vendor video decoder listed")
        } else {
            if (chip.none { it.mime.equals(HEVC, true) }) add("no chip HEVC decoder")
            if (chip.none { it.mime.equals(AVC, true) }) add("no chip H.264 decoder")
            if (chip.none { it.mime.equals(AV1, true) }) add("no chip AV1 decoder")
            if (chip.none { it.mime.equals(VP9, true) }) add("no chip VP9 decoder")
        }
    }

    private fun size(limit: Size, label: String): String =
        if (limit.known) "$label ${limit.width}x${limit.height}" else "$label ?"

    private const val MEBIBYTE = 1024L * 1024L

    /**
     * An 8 GB phone reports 7.2 to 7.6 GiB, some a little less: the kernel and the chip keep the rest. A 6 GB
     * one stays under 5.8. The engine draws its own line for converting ahead in the same place.
     */
    private const val STRONG_MB = 6600L
}
