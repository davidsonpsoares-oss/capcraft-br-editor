package io.github.artcraftandroid.capcraft.ui.export

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import io.github.artcraftandroid.capcraft.core.exportPressure
import kotlinx.coroutines.*

/** One monitor per accepted attempt. Sampling is independent of Compose redraws. */
internal class ExportMonitor(private val app: Context, val flags: Int) {
    private val started = SystemClock.elapsedRealtime()
    private val am = app.getSystemService(ActivityManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private var peak = 0L
    private var heat = -1
    private var battery: Int? = null
    private var ram = 0L
    private var level = 0
    private var cool = 0
    private var changes = 0
    private var finished = false
    private var previous = 0f
    private var best = 0f
    @Volatile var fraction = 0f

    private val worker = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
        while (isActive) {
            runCatching { sample() }
            delay(1500)
        }
    }

    @Synchronized private fun sample() {
        if (finished) return
        val info = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        ram = info.totalMem / 1048576
        peak = maxOf(peak, Debug.getPss())
        val status = if (Build.VERSION.SDK_INT >= 29) power?.currentThermalStatus ?: -1 else -1
        heat = maxOf(heat, status)
        runCatching {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE }?.let { battery = maxOf(battery ?: it, it) }
        }
        if (flags and Astra.ADAPTIVE == 0) return
        val delta = fraction - previous
        previous = fraction
        if (fraction < 0.9f && delta > 0) best = maxOf(best * 0.94f, delta)
        val target = when {
            info.lowMemory || info.availMem < maxOf(512L shl 20, info.threshold * 2) || status >= 3 -> 2
            info.availMem < (1024L shl 20) || status >= 2 ||
                (delta > 0 && delta < best * 0.5f && fraction < 0.9f) -> 1
            else -> 0
        }
        if (target >= level) cool = 0 else cool++
        val next = when {
            target > level -> target
            cool >= 6 -> { cool = 0; level - 1 }
            else -> level
        }
        if (next != level) {
            level = next
            changes++
            exportPressure(level.toUInt())
        }
    }

    @Synchronized fun finish() {
        if (finished) return
        finished = true
        worker.cancel()
        if (flags and Astra.ADAPTIVE != 0) exportPressure(0u)
    }
}
