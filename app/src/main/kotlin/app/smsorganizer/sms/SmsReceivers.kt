package app.smsorganizer.sms

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import app.smsorganizer.App
import app.smsorganizer.data.Incoming
import app.smsorganizer.ai.AiReviewWorker
import app.smsorganizer.notify.Clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles both broadcasts:
 *  - SMS_DELIVER (we are the default app): we MUST persist the message to the system provider ourselves.
 *  - SMS_RECEIVED (read-only mode, not default): the system already stored it; we only index it.
 * When we are default, SMS_RECEIVED is ignored so nothing is processed twice.
 */
abstract class BaseSmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val isDeliver = intent.action == Telephony.Sms.Intents.SMS_DELIVER_ACTION
        val isDefault = DefaultSmsRole.isDefault(ctx)
        if (!isDeliver && isDefault) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return
        val sender = parts[0].displayOriginatingAddress ?: parts[0].originatingAddress ?: return
        val body = parts.joinToString("") { it.displayMessageBody ?: "" } // multipart messages arrive as several PDUs
        val ts = parts[0].timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
        val subId = intent.getIntExtra("subscription", -1) // dual-SIM: which SIM received it

        val app = ctx.applicationContext as App
        val pending = goAsync()
        app.scope.launch(Dispatchers.IO) {
            try {
                val providerId = if (isDeliver && isDefault) SmsProvider.insertInbox(ctx, sender, body, ts, subId) else null
                app.repo.ingest(Incoming(sender, body, ts, subId, providerId))?.let { saved ->
                    val st = app.settings.flow.first()
                    app.notifier.notify(saved, st)
                    val code = saved.otp
                    if (code != null && !saved.locked) {
                        if (st.otpAutoCopy) Clip.copyCode(ctx, code, st.clipboardClearSec)
                        if (st.otpPopup) app.otpEvents.tryEmit(saved)   // the open app shows the special OTP popup
                    }
                    // New unsorted number: wake the AI manager once. It sleeps again as soon as nothing is left to sort.
                    if (saved.aiState == 1) AiReviewWorker.enqueue(ctx, st)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class SmsDeliverReceiver : BaseSmsReceiver()
class SmsReceivedReceiver : BaseSmsReceiver()

object SmsProvider {
    fun insertInbox(ctx: Context, address: String, body: String, ts: Long, subId: Int): Long? = runCatching {
        val v = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address); put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis()); put(Telephony.Sms.DATE_SENT, ts)
            put(Telephony.Sms.READ, 0); put(Telephony.Sms.SEEN, 0)
            if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
        }
        ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, v)?.lastPathSegment?.toLongOrNull()
    }.getOrNull()

    fun insertSent(ctx: Context, address: String, body: String, subId: Int): Long? = runCatching {
        val v = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address); put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis()); put(Telephony.Sms.READ, 1)
            if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
        }
        ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v)?.lastPathSegment?.toLongOrNull()
    }.getOrNull()

    /** Deletes from the phone's own SMS store. Only possible (and only attempted) while we are the default SMS app. */
    fun deleteByProviderIds(ctx: Context, ids: List<Long>) {
        if (ids.isEmpty() || !DefaultSmsRole.isDefault(ctx)) return
        runCatching { ids.chunked(200).forEach { c -> ctx.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms._ID} IN (${c.joinToString(",")})", null) } }
    }
}
