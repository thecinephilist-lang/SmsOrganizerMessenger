package app.smsorganizer.sms

import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import app.smsorganizer.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Outbound SMS. The sent message is stored in the phone's SMS store (when we are the default app) and in the conversation. */
object SmsSender {
    fun send(ctx: Context, to: String, text: String, subId: Int = -1): Boolean {
        val ok = runCatching {
            @Suppress("DEPRECATION")
            val sm: SmsManager = when {
                subId >= 0 -> SmsManager.getSmsManagerForSubscriptionId(subId)
                Build.VERSION.SDK_INT >= 31 -> ctx.getSystemService(SmsManager::class.java)
                else -> SmsManager.getDefault()
            }
            val parts = sm.divideMessage(text)
            if (parts.size > 1) sm.sendMultipartTextMessage(to, null, parts, null, null)
            else sm.sendTextMessage(to, null, text, null, null)
            true
        }.getOrDefault(false)
        if (ok) {
            val app = ctx.applicationContext as? App
            app?.scope?.launch(Dispatchers.IO) {
                val pid = if (DefaultSmsRole.isDefault(ctx)) SmsProvider.insertSent(ctx, to, text, subId) else null
                app.repo.recordOutgoing(to, text, subId, pid)
            }
        }
        return ok
    }
}
