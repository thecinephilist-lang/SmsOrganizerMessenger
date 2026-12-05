package app.smsorganizer.notify

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/** Copies a code flagged as sensitive (hidden from clipboard previews on Android 13+) and clears it again after [clearSec] seconds (0 = keep). */
object Clip {
    fun copyCode(ctx: Context, text: String, clearSec: Int = 30) {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText("code", text)
        if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        runCatching { cm.setPrimaryClip(clip) }
        if (clearSec > 0) Handler(Looper.getMainLooper()).postDelayed({
            runCatching { if (Build.VERSION.SDK_INT >= 28 && cm.primaryClip?.getItemAt(0)?.text?.toString() == text) cm.clearPrimaryClip() }
        }, clearSec * 1000L)
    }
}
