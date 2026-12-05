package app.smsorganizer.ai

import android.content.Context
import android.os.Build
import androidx.work.*
import app.smsorganizer.App
import app.smsorganizer.data.AppSettings
import app.smsorganizer.domain.Perf
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Background AI review, off the SMS receive path, scheduled only while there is something to sort:
 *  - waits for the phone to be idle (and not low on battery) unless you changed that in Settings
 *  - handles one small batch, then queues the next batch only if messages are still waiting
 *  - when nothing is left it schedules nothing, so the AI is fully asleep until a new unsorted number writes to you
 */
class AiReviewWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val s = app.settings.flow.first()
        val r = AiAgent(app).runReview()
        return when {
            r.busy -> Result.success()
            r.retryLater -> Result.retry()
            r.remaining > 0 && r.reviewed > 0 -> { enqueue(applicationContext, s, NEXT, 3); Result.success() }
            else -> Result.success()   // nothing left to sort: sleep
        }
    }

    companion object {
        private const val FIRST = "ai_review"
        private const val NEXT = "ai_review_next"

        /** Queue a review run. Does nothing in Very lite (no background AI at all). */
        fun enqueue(ctx: Context, s: AppSettings, name: String = FIRST, delayMin: Long = 0) {
            if (!Perf.profile(s.perfMode).backgroundReview) return
            val remote = s.aiProvider == "remote" && s.aiNetworkAllowed
            val c = Constraints.Builder()
                .setRequiredNetworkType(if (remote) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
                .setRequiresBatteryNotLow(true)
                .setRequiresCharging(s.aiChargingOnly)
                .apply { if (Build.VERSION.SDK_INT >= 23) setRequiresDeviceIdle(s.aiIdleOnly) }
                .build()
            val req = OneTimeWorkRequestBuilder<AiReviewWorker>().setConstraints(c)
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, req)
        }

        /** Cancels everything queued (used when you switch to Very lite). */
        fun cancelAll(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork(FIRST); WorkManager.getInstance(ctx).cancelUniqueWork(NEXT) }
    }
}
