package app.smsorganizer.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import app.smsorganizer.domain.Perf
import app.smsorganizer.domain.PerfMode

data class DeviceInfo(val ramMb: Long, val cores: Int, val lowRam: Boolean, val sdk: Int, val recommended: PerfMode) {
    fun summary(): String = "%.1f GB RAM · %d CPU cores · Android %d%s".format(ramMb / 1024.0, cores, sdk, if (lowRam) " · low-memory device" else "")
}

/** Looks at this phone once so the app can suggest how hard the AI manager may work. Nothing is stored or sent anywhere. */
object DeviceCheck {
    fun read(ctx: Context): DeviceInfo {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
        val ramMb = mi.totalMem / (1024 * 1024)
        val cores = Runtime.getRuntime().availableProcessors()
        val low = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        return DeviceInfo(ramMb, cores, low, Build.VERSION.SDK_INT, Perf.recommend(ramMb, cores, low, Build.VERSION.SDK_INT))
    }
}
