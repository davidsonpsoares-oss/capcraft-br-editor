package io.github.artcraftandroid.capcraft

import android.app.Application
import android.app.LocaleManager
import android.content.ComponentCallbacks2
import android.os.Build
import android.os.LocaleList
import android.system.Os
import io.github.artcraftandroid.capcraft.core.init
import io.github.artcraftandroid.capcraft.core.setDecoderInstances
import io.github.artcraftandroid.capcraft.core.setDecoderLimits
import io.github.artcraftandroid.capcraft.core.setPreviewBudget
import io.github.artcraftandroid.capcraft.core.trimIdleReaders
import io.github.artcraftandroid.capcraft.core.trimMemory
import io.github.artcraftandroid.capcraft.core.debugPerfEnabled
import io.github.artcraftandroid.capcraft.core.mediacodecSeatLimit
import io.github.artcraftandroid.capcraft.engine.DeviceCapabilities
import io.github.artcraftandroid.capcraft.engine.PerfFlags
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Whether [id] is one of CapCraft BR's: the delivered app, the earlier one, or a test build of either. */
internal fun brazilian(id: String): Boolean =
    id.removeSuffix(".debug").removeSuffix(".teste").let { it.endsWith(".br") || it.startsWith("br.com.capcraft.") }

class CapCraftApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT < 33 || !brazilian(packageName)) return
        val preferences = getSharedPreferences("localization", MODE_PRIVATE)
        if (preferences.getBoolean("initial_locale_selected", false)) return
        val localeManager = getSystemService(LocaleManager::class.java)
        if (localeManager.applicationLocales.isEmpty) {
            localeManager.applicationLocales = LocaleList.forLanguageTags("pt-BR")
        }
        preferences.edit().putBoolean("initial_locale_selected", true).apply()
    }

    /** The engine, started once per process on a background thread. */
    val engine: Deferred<Result<Unit>> by lazy {
        scope.async {
            runCatching {
                // Rust's temporary folder and home on Android are not the app's own: point them at
                // it before the library first reads them.
                Os.setenv("TMPDIR", cacheDir.absolutePath, true)
                Os.setenv("HOME", filesDir.absolutePath, true)
                File(cacheDir, "exports").mkdirs()
                init(filesDir.absolutePath, cacheDir.absolutePath)
                NativeContext.start(this@CapCraftApplication)
                PerfFlags.install()
                // What the chip's codec list actually says: its decoder count (not a guess) for the
                // engine's MediaCodec seats, and the largest picture each decoder takes, so a 4K
                // source is not spent on a 1080p session that can only refuse it. A probe that
                // fails leaves the engine its own defaults, exactly as before.
                runCatching {
                    val caps = DeviceCapabilities.probe(this@CapCraftApplication)
                    io.github.artcraftandroid.capcraft.ui.Motion.calm = caps.profile == DeviceCapabilities.Profile.LIGHT
                    if (PerfFlags.isEnabled(PerfFlags.THUMB_RETRY)) {
                        io.github.artcraftandroid.capcraft.ui.editor.Thumbs.configureStripCache(caps.memoryClassMb)
                    }
                    // The profile's reader ceiling, never more than the chip itself reports.
                    setDecoderInstances(
                        if (caps.instances > 0) minOf(caps.instances, caps.budget.readers) else caps.budget.readers
                    )
                    val limits = DeviceCapabilities.mimeCeilings(caps.videoDecoders, caps.budget.readers)
                    io.github.artcraftandroid.capcraft.core.setMimeReaders(limits[0], limits[1], limits[2], limits[3])
                    setPreviewBudget(caps.budget.prefetch, caps.budget.cacheMb)
                    setDecoderLimits(
                        caps.limits.avc.width, caps.limits.avc.height,
                        caps.limits.hevc.width, caps.limits.hevc.height,
                        caps.limits.av1.width, caps.limits.av1.height,
                        caps.limits.vp9.width, caps.limits.vp9.height,
                    )
                    android.util.Log.i("CapCraft", DeviceCapabilities.summary(caps))
                    // The seat limit the engine actually holds after that list
                    // was applied, for a performance session; same switch and
                    // tag as the engine's own lines.
                    if (debugPerfEnabled()) {
                        android.util.Log.i(
                            "CCBR_PERF",
                            "startup seat_limit=${mediacodecSeatLimit()} reported=${caps.instances}",
                        )
                    }
                }.onFailure { error ->
                    android.util.Log.w("CapCraft", "device probe failed; engine defaults kept", error)
                }
                engineLoaded = true
            }
        }
    }

    @Volatile
    private var engineLoaded = false

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (engineLoaded && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            io.github.artcraftandroid.capcraft.ui.editor.Thumbs.trim(level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            // still in use and the system short of memory: the readers nothing is decoding from go, what plays stays
            if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                scope.launch { runCatching { trimIdleReaders() } }
            }
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && engineLoaded) {
            scope.launch { runCatching { trimMemory() } }
        }
    }
}
