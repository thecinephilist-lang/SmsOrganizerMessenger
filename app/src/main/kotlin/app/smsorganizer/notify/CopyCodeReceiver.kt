package app.smsorganizer.notify

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.smsorganizer.App
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** The "Copy" button on a code notification. Never exported: only our own PendingIntent can reach it. */
class CopyCodeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val code = intent.getStringExtra(EXTRA_CODE) ?: return
        val sec = runCatching { runBlocking { (ctx.applicationContext as App).settings.flow.first().clipboardClearSec } }.getOrDefault(30)
        Clip.copyCode(ctx, code, sec)
        ctx.getSystemService(NotificationManager::class.java)?.cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
    }
    companion object { const val EXTRA_CODE = "code"; const val EXTRA_NOTIFICATION_ID = "nid" }
}
