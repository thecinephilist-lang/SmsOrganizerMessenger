package app.smsorganizer.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import app.smsorganizer.App
import app.smsorganizer.R
import app.smsorganizer.data.AppSettings
import app.smsorganizer.data.MessageEntity
import app.smsorganizer.ui.MainActivity

class Notifier(private val ctx: Context) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CH_MSG, "Messages", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_OTP, "Codes & priority", NotificationManager.IMPORTANCE_HIGH).apply { description = "One-time codes and priority people" })
        }
    }

    private fun openIntent(m: MessageEntity) = PendingIntent.getActivity(
        ctx, m.id.toInt(),
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_MESSAGE_ID, m.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Silenced (junk / pending) messages never notify. Android 13+ requires the runtime permission. */
    fun notify(m: MessageEntity, st: AppSettings) {
        if (!st.notifyEnabled || m.silenced || m.seen || m.outgoing) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val code = m.otp
        val isOtp = code != null && !m.locked
        val who = (ctx.applicationContext as? App)?.contacts?.nameFor(m.sender) ?: m.sender
        val showText = st.notifyShowText && !m.locked
        val text = when {
            m.locked -> "Locked. Open the app and enter your PIN."
            isOtp && st.otpInNotification -> "Code: $code"
            isOtp -> "Verification code"
            showText -> m.body
            else -> "New message"
        }
        val b = NotificationCompat.Builder(ctx, if (isOtp || m.priority) CH_OTP else CH_MSG)
            .setSmallIcon(R.drawable.ic_stat_sms)
            .setContentTitle(if (m.locked) "New message" else who)
            .setContentText(text)
            .setPriority(if (isOtp || m.priority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            // Locked text and codes are PRIVATE: hidden on the lock screen, shown once the phone is unlocked.
            .setVisibility(if (isOtp || m.locked) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(NotificationCompat.Builder(ctx, CH_MSG).setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("New message").build())
            .setContentIntent(openIntent(m)).setAutoCancel(true)
        if (showText && !isOtp) b.setStyle(NotificationCompat.BigTextStyle().bigText(m.body))
        if (isOtp && code != null) {
            val copy = Intent(ctx, CopyCodeReceiver::class.java).putExtra(CopyCodeReceiver.EXTRA_CODE, code).putExtra(CopyCodeReceiver.EXTRA_NOTIFICATION_ID, m.id.toInt())
            b.addAction(0, "Copy code", PendingIntent.getBroadcast(ctx, m.id.toInt(), copy, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        nm.notify(m.id.toInt(), b.build())
    }

    private companion object { const val CH_MSG = "messages"; const val CH_OTP = "otp" }
}
