package app.smsorganizer.sms

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import app.smsorganizer.data.Incoming
import app.smsorganizer.data.MessageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the existing system SMS store into the local organizer DB, in small batches. Needs READ_SMS (granted via the role). */
class SmsImporter(private val ctx: Context, private val repo: MessageRepository) {
    suspend fun importInbox(): Int = import(Telephony.Sms.Inbox.CONTENT_URI, outgoing = false)

    /** Sent messages, so conversations show both sides. Not sorted or queued for the AI. */
    suspend fun importSent(): Int = import(Telephony.Sms.Sent.CONTENT_URI, outgoing = true)

    private suspend fun import(uri: Uri, outgoing: Boolean): Int = withContext(Dispatchers.IO) {
        var total = 0
        try {
            val cols = arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
                Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID)
            ctx.contentResolver.query(uri, cols, null, null, "${Telephony.Sms.DATE} DESC")?.use { c ->
                val batch = ArrayList<Incoming>(200)
                while (c.moveToNext()) {
                    val addr = c.getString(1) ?: continue
                    batch += Incoming(addr, c.getString(2) ?: "", c.getLong(3), c.getInt(5).takeIf { it >= 0 } ?: -1, c.getLong(0), c.getInt(4) == 1, outgoing)
                    if (batch.size == 200) { total += repo.ingestAll(batch).size; batch.clear() }
                }
                if (batch.isNotEmpty()) total += repo.ingestAll(batch).size
            }
        } catch (_: SecurityException) { /* permission revoked mid-import */ }
        total
    }
}
