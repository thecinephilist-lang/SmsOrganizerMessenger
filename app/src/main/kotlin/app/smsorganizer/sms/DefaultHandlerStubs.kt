package app.smsorganizer.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * MMS is out of scope for now, but the default-SMS role requires these components to exist.
 * They intentionally do nothing. See docs/PLAY_COMPLIANCE.md for the Play review implication.
 */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { /* MMS not supported yet */ }
}

/** "Respond via message" (reject-call-with-text). Sends the supplied text through SmsSender. */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val to = intent?.data?.schemeSpecificPart?.substringBefore('?')
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (!to.isNullOrBlank() && !text.isNullOrBlank()) SmsSender.send(this, to, text)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
