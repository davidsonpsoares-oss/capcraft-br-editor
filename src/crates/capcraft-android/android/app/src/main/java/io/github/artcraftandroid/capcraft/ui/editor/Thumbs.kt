package io.github.artcraftandroid.capcraft.ui.editor

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.mutableIntStateOf
import io.github.artcraftandroid.capcraft.core.MobileException
import io.github.artcraftandroid.capcraft.core.filmstrip
import io.github.artcraftandroid.capcraft.core.still
import io.github.artcraftandroid.capcraft.core.waveform
import io.github.artcraftandroid.capcraft.engine.PerfFlags
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.toBitmap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The timeline's pictures and waveforms, made off the main thread and kept in memory. A miss starts
 * the work and returns null; [version] changes when anything arrives, so the timeline redraws.
 */
object Thumbs {
    private val trace = ThumbTrace(
        enabled = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "debug.capcraft.thumb_trace") == "1"
        }.getOrDefault(false),
        sink = { android.util.Log.i("CapCraftThumb", it) },
    )
    private val ledger = ThumbLedger(trace, onTransient = ::retryAfterBusy)

    fun suspendForExport() {
        ledger.suspend()
        trim(clearAll = true)
    }

    /** The export is over; its screen bumps [version] after this, so the timeline asks again. */
    fun resumeAfterExport() { ledger.resume() }

    val version = mutableIntStateOf(0)
    private val scope = CoroutineScope(SupervisorJob() + Threads.thumbnails)
    private val strips = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val waves = LruCache<String, FloatArray>(256)
    private val retryScheduled = AtomicBoolean()

    internal fun configureStripCache(memoryClassMb: Int) {
        strips.resize((memoryClassMb / 8).coerceIn(32, 96) * 1024 * 1024)
    }

    internal fun renewForCopies() {
        ledger.renew()
        version.intValue++
    }

    private fun retryAfterBusy() {
        if (!retryScheduled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.Main) {
            delay(250)
            retryScheduled.set(false)
            version.intValue++
        }
    }

    /** Gives back cached strips and waveforms when memory runs low or a project closes. */
    fun trim(clearAll: Boolean = false) {
        if (clearAll) {
            // a closed project or a hidden app: what is being made now belongs to what was cleared
            ledger.renew()
            strips.evictAll()
            waves.evictAll()
        } else {
            strips.trimToSize(strips.maxSize() / 2)
        }
    }

    /** A strip of [count] frames of [path] between two source times, [height] pixels tall. */
    fun strip(path: String, fromUs: Long, toUs: Long, count: Int, height: Int): Bitmap? {
        if (count <= 0 || height <= 0) return null
        val key = "s|$path|$fromUs|$toUs|$count|$height"
        val shape = "span=$fromUs-${toUs}us tiles=$count h=$height"
        strips.get(key)?.let { ledger.hit(key, shape); return it }
        val ticket = ledger.admit(key, shape) ?: return null
        scope.launch {
            val redraw = ledger.run(key, shape, ticket,
                { filmstrip(path, fromUs, toUs, count.toUInt(), height.toUInt()).toBitmap() }) { strips.put(key, it) }
            if (redraw) withContext(Dispatchers.Main) { version.intValue++ }
        }
        return null
    }

    /** A still (a photo, or a frame of a video at [atUs]) [width] pixels across. */
    fun still(path: String, atUs: Long, width: Int): Bitmap? {
        if (width <= 0) return null
        val key = "p|$path|$atUs|$width"
        val shape = "at=${atUs}us w=$width"
        strips.get(key)?.let { ledger.hit(key, shape); return it }
        val ticket = ledger.admit(key, shape) ?: return null
        scope.launch {
            val redraw = ledger.run(key, shape, ticket,
                { still(path, atUs, width.toUInt()).toBitmap() }) { strips.put(key, it) }
            if (redraw) withContext(Dispatchers.Main) { version.intValue++ }
        }
        return null
    }

    /** [buckets] peaks of [path] between two source times, 0..1. */
    fun wave(path: String, project: String, fromUs: Long, toUs: Long, buckets: Int): FloatArray? {
        if (buckets <= 0) return null
        val key = "w|$path|$fromUs|$toUs|$buckets"
        val shape = "span=$fromUs-${toUs}us buckets=$buckets"
        waves.get(key)?.let { ledger.hit(key, shape); return it }
        val ticket = ledger.admit(key, shape) ?: return null
        scope.launch {
            val redraw = ledger.run(key, shape, ticket,
                { waveform(path, project, fromUs, toUs, buckets.toUInt()).toFloatArray() }) { waves.put(key, it) }
            if (redraw) withContext(Dispatchers.Main) { version.intValue++ }
        }
        return null
    }
}

/**
 * How one request of [Thumbs] ended. [redraws] is whether the timeline's version is bumped after it;
 * [missing] whether its tile is still empty. A missing tile with no redraw coming stays empty until
 * something unrelated redraws the timeline.
 */
internal enum class ThumbOutcome(val redraws: Boolean, val missing: Boolean) {
    /** Already in memory. */
    HIT(false, false),
    /** Started now. Not an end: one of the outcomes below follows. */
    QUEUED(false, true),
    /** The same key is being made already; that request redraws when it ends. */
    DUPLICATE(false, true),
    /** Asked while an export holds the thumbnails back: nothing started, and nothing redraws. */
    REFUSED_SUSPENDED(false, true),
    /** Started, then an export came: dropped before decoding, and nothing redraws. */
    ABORTED_STALE(false, true),
    /** Made and kept: a picture, black or not. */
    DONE(true, false),
    /** Made after an export cleared the cache: not kept, the timeline asks again. */
    DISCARDED_STALE(true, true),
    /** The engine failed or gave nothing: not kept, and the timeline asks again at once. */
    FAILED(true, true),
    /** Two attempts failed in this generation: left empty on purpose until a new one, with no loop. */
    GAVE_UP(false, true);

    /** A tile left empty with no redraw on its way. */
    val silent get() = missing && !redraws && this != DUPLICATE && this != QUEUED && this != GAVE_UP
}

/**
 * The thumbnail trace: each request by an opaque key (a hash of the cache key, never the file's path)
 * and the generation it belongs to, with what became of it. Off, it records and builds nothing.
 */
internal class ThumbTrace(val enabled: Boolean, private val sink: (String) -> Unit) {
    private val last = object : LinkedHashMap<String, ThumbOutcome>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ThumbOutcome>?) = size > 512
    }

    fun record(key: String, shape: String, generation: Long, outcome: ThumbOutcome, detail: String = "") {
        if (!enabled) return
        val opaque = opaque(key)
        synchronized(last) { last[opaque] = outcome }
        sink("thumb key=$opaque kind=${key.substringBefore('|')} gen=$generation $shape ${outcome.name}" +
            if (detail.isEmpty()) "" else " $detail")
    }

    /** What the request for [key] last ended as, while the trace is on. */
    fun outcomeOf(key: String): ThumbOutcome? = synchronized(last) { last[opaque(key)] }

    /** The opaque keys whose tile is empty with no redraw coming. */
    fun silent(): List<String> = synchronized(last) { last.filterValues { it.silent }.keys.toList() }

    companion object {
        fun opaque(key: String) = key.hashCode().toUInt().toString(16).padStart(8, '0')
    }
}

/**
 * The bookkeeping of [Thumbs]' requests, apart from Android and the engine: which keys are being made,
 * which generation a result belongs to (an export bumps it and clears the cache), and what each request
 * ended as, told to [trace]. A key is tried at most [ATTEMPTS] times a generation without success, so a
 * strip that will not decode is not asked for again on every redraw; only its owner frees a key's
 * pending mark, so a late job of an old generation never frees the mark of a newer request.
 */
internal class ThumbLedger(
    private val trace: ThumbTrace,
    private val retryEnabled: () -> Boolean = { PerfFlags.isEnabled(PerfFlags.THUMB_RETRY) },
    private val onTransient: () -> Unit = {},
) {
    @Volatile var suspended = false
        private set
    @Volatile var generation = 0L
        private set
    /** The keys being made, each with the generation of the request that owns it. */
    private val pending = ConcurrentHashMap<String, Long>()
    /** Attempts without success, by key, in the generation they were counted in. */
    private val attempts = ConcurrentHashMap<String, Pair<Long, Int>>()

    @Synchronized fun suspend() {
        suspended = true
        generation++
        attempts.clear()
    }

    /** A new generation: what is being made now is not kept, and every key gets its attempts back. */
    @Synchronized fun renew() {
        generation++
        attempts.clear()
    }

    fun resume() { suspended = false }

    fun hit(key: String, shape: String) {
        if (trace.enabled) trace.record(key, shape, generation, ThumbOutcome.HIT)
    }

    /** A miss on [key]: the generation to make it under, or null when nothing is started. */
    fun admit(key: String, shape: String): Long? {
        val ticket = generation
        if (suspended) {
            trace.record(key, shape, ticket, ThumbOutcome.REFUSED_SUSPENDED)
            return null
        }
        val owner = pending[key]
        if (owner == ticket) {
            trace.record(key, shape, ticket, ThumbOutcome.DUPLICATE)
            return null
        }
        if ((attempts[key]?.takeIf { it.first == ticket }?.second ?: 0) >= ATTEMPTS) {
            trace.record(key, shape, ticket, ThumbOutcome.GAVE_UP)
            return null
        }
        // a mark left by an older generation's job is taken over rather than waited for
        val claimed = if (owner == null) pending.putIfAbsent(key, ticket) == null else pending.replace(key, owner, ticket)
        if (!claimed) {
            trace.record(key, shape, ticket, ThumbOutcome.DUPLICATE)
            return null
        }
        attempts.compute(key) { _, counted ->
            if (counted == null || counted.first != ticket) ticket to 1 else ticket to counted.second + 1
        }
        trace.record(key, shape, ticket, ThumbOutcome.QUEUED)
        return ticket
    }

    /**
     * Makes [key] under [ticket] and [store]s it while its generation is still current; frees the key
     * whatever happens. Whether the timeline should redraw.
     */
    fun <T : Any> run(key: String, shape: String, ticket: Long, make: () -> T?, store: (T) -> Unit): Boolean {
        try {
            if (suspended || ticket != generation) {
                trace.record(key, shape, ticket, ThumbOutcome.ABORTED_STALE)
                return false
            }
            val made = runCatching(make)
            val value = made.getOrNull()
            if (value == null) {
                // the kind of failure only: a message can carry the file's path
                val error = made.exceptionOrNull()
                if (retryEnabled() && isTransient(error)) {
                    attempts.computeIfPresent(key) { _, counted ->
                        if (counted.first != ticket) counted
                        else if (counted.second == 1) null
                        else ticket to counted.second - 1
                    }
                    trace.record(key, shape, ticket, ThumbOutcome.FAILED, "transient")
                    if (ticket == generation && !suspended) onTransient()
                    return false
                }
                val why = error?.let { it::class.java.simpleName } ?: "null"
                trace.record(key, shape, ticket, ThumbOutcome.FAILED, why)
            } else {
                synchronized(this) {
                    if (ticket == generation) {
                        store(value)
                        attempts.remove(key)
                        trace.record(key, shape, ticket, ThumbOutcome.DONE)
                    } else {
                        trace.record(key, shape, ticket, ThumbOutcome.DISCARDED_STALE)
                    }
                }
            }
        } finally {
            pending.remove(key, ticket)
        }
        return true
    }

    private fun isTransient(error: Throwable?): Boolean =
        error is CancellationException || error is MobileException.Busy ||
            (error is MobileException && transientHints.any { error.message.orEmpty().contains(it, ignoreCase = true) })

    companion object {
        private val transientHints = listOf("waiting", "busy", "suspended", "cancel", "aguardando", "ocupado")
        /** Tries of one key in one generation that may fail before it is left alone. */
        const val ATTEMPTS = 2
    }
}
