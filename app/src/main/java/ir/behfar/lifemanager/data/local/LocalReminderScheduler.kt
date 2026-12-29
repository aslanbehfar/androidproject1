package ir.behfar.lifemanager.data.local

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object LocalReminderScheduler {
    private const val CHANNEL_ID = "lifemanager_local_reminders"

    fun schedule(context: Context, recordId: String, title: String, details: String, reminderAt: Long) {
        val delay = (reminderAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<LocalReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(
                LocalReminderWorker.KEY_ID to recordId,
                LocalReminderWorker.KEY_TITLE to title,
                LocalReminderWorker.KEY_DETAILS to details
            ))
            .addTag(workName(recordId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(recordId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancel(context: Context, recordId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(recordId))
    }

    private fun workName(recordId: String) = "lifemanager_reminder_$recordId"

    internal fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "یادآورهای LifeManager",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "یادآوری‌های خودرو و سلامت" }
            )
        }
    }

    internal fun show(context: Context, title: String, details: String, id: Int) {
        ensureChannel(context)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.ifBlank { "یادآور LifeManager" })
            .setContentText(details.ifBlank { "زمان یادآوری رسیده است." })
            .setStyle(Notification.BigTextStyle().bigText(details.ifBlank { "زمان یادآوری رسیده است." }))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }
}

class LocalReminderWorker(
    context: Context,
    parameters: WorkerParameters
) : Worker(context, parameters) {
    override fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val details = inputData.getString(KEY_DETAILS).orEmpty()
        val id = inputData.getString(KEY_ID).orEmpty()
        return try {
            LocalReminderScheduler.show(applicationContext, title, details, id.hashCode())
            Result.success()
        } catch (_: SecurityException) {
            // Notification permission may be denied; the reminder remains saved in the app.
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_ID = "record_id"
        const val KEY_TITLE = "title"
        const val KEY_DETAILS = "details"
    }
}
