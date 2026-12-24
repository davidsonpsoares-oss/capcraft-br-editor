package io.github.artcraftandroid.capcraft.ui.export

import kotlin.math.ceil

/** Why a preflight stopped the export before it began. */
internal enum class PreflightFailure { MISSING_ORIGINAL, CODEC, SPACE, SPACE_UNKNOWN, RESOURCES }

/** One step of the preflight, in the order they run. */
internal sealed interface PreflightStep {
    /** The [index]th distinct original, of [count]. */
    data class Original(val index: Int, val count: Int, val path: String) : PreflightStep
    data object Codec : PreflightStep
    data object Space : PreflightStep
    data object Resources : PreflightStep
}

/**
 * The checks an export makes before it starts, apart from Android: each distinct original the project
 * uses, one at a time, then three final checks - the output codec, the free space with a 20% margin, and
 * the phone's memory and heat. The share done is steps passed over all steps; a failed step never moves
 * it on, and the result holds only for the [revision] it was made at.
 */
internal class ExportPreflight(val revision: ULong, paths: List<String>) {
    /** The originals, each once, in the order given. */
    val originals: List<String> = paths.filter { it.isNotBlank() }.distinct()
    val steps: List<PreflightStep> =
        originals.mapIndexed { i, path -> PreflightStep.Original(i + 1, originals.size, path) } +
            listOf(PreflightStep.Codec, PreflightStep.Space, PreflightStep.Resources)
    val total get() = steps.size

    var done = 0
        private set
    var failure: PreflightFailure? = null
        private set
    /** The original that failed, when one did. */
    var failedOriginal: String? = null
        private set
    var cancelled = false
        private set

    /** The step to run next, or null when all passed, one failed or the user went back. */
    val next: PreflightStep? get() = if (failure != null || cancelled) null else steps.getOrNull(done)

    /** Steps passed over all steps; 1 only when every one passed. */
    val fraction: Float get() = done.toFloat() / total

    /** The "X/Y" of the originals: the one being checked, or the last once they are all done. */
    val originalShown: Int get() = if (originals.isEmpty()) 0 else minOf(done + 1, originals.size)

    fun pass() {
        check(next != null) { "nothing to pass" }
        done++
    }

    fun fail(why: PreflightFailure) {
        val step = next ?: return
        failure = why
        if (step is PreflightStep.Original) failedOriginal = step.path
    }

    /** Back to editing: the checks stop and no export may start from them. */
    fun cancel() { cancelled = true }

    /** Whether the export may start now, with the project at [current]. */
    fun ready(current: ULong) = failure == null && !cancelled && done == total && current == revision
}

/** The 20% kept free over what the export is worked out to need. */
internal const val SPACE_MARGIN = 1.2

/**
 * The bytes an export of [seconds] at [videoKbps] needs on its volume at its peak: the rendered video and
 * the mixed sound, the muxed file written beside them, and the copy published to the gallery - all on the
 * phone's own storage - plus the margin. Null when it cannot be worked out.
 */
internal fun exportBytesNeeded(videoKbps: Int, seconds: Double, audioKbps: Int = 192): Long? {
    if (videoKbps <= 0 || audioKbps < 0 || !seconds.isFinite() || seconds <= 0.0) return null
    val stream = (videoKbps + audioKbps) * 1000.0 / 8.0 * seconds
    val peak = stream * 3 // temporaries, mux, publication
    return ceil(peak * SPACE_MARGIN).toLong()
}

/** Whether [free] bytes hold [needed]; null when either is unknown. */
internal fun enoughSpace(free: Long?, needed: Long?): Boolean? =
    if (free == null || free < 0 || needed == null) null else free >= needed

/** Android's thermal status from which an export is not started: severe and above. */
internal const val THERMAL_SEVERE = 3

/** Whether memory and heat allow an export now; a status below 0 is unknown and not held against it. */
internal fun resourcesAllow(lowMemory: Boolean, thermalStatus: Int) = !lowMemory && thermalStatus < THERMAL_SEVERE
