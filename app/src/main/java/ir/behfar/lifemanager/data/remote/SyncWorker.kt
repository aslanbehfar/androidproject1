package ir.behfar.lifemanager.data.remote

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.behfar.lifemanager.data.local.FamilyStore
import ir.behfar.lifemanager.data.local.LifeManagerDatabase
import ir.behfar.lifemanager.data.local.SessionStore
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SessionStore(applicationContext)
        var session = sessionStore.load() ?: return Result.success()
        val dao = LifeManagerDatabase.getInstance(applicationContext).lifeManagerDao()
        val remote = ArianetRestClient()
        val auth = ArianetAuthClient()

        return try {
            // Validate cached family selection against current server membership.
            var memberSpaceIds = remote.getFamilies(session).map { it.id }.toSet()
            val pending = dao.getPendingOperations(100)
            for (operation in pending) {
                try {
                    suspend fun send(current: ArianetSession) {
                        when (operation.entityType) {
                            "account" -> {
                                val item = dao.getAccountById(operation.entityId)
                                if (item != null) remote.upsertAccount(item, current)
                            }
                            "transaction" -> {
                                val item = dao.getTransactionById(operation.entityId)
                                if (item != null) remote.upsertTransaction(item, current)
                            }
                            "task" -> {
                                val item = dao.getTaskById(operation.entityId)
                                if (item != null) remote.upsertTask(item, current)
                            }
                            "finance_record" -> {
                                val item = dao.getFinanceRecordById(operation.entityId)
                                if (item != null) remote.upsertFinanceRecord(item, current)
                            }
                            "daily_note" -> {
                                val item = dao.getDailyNoteById(operation.entityId)
                                // Only family-scoped notes are allowed onto the server.
                                if (item != null && item.sharedSpaceId != null &&
                                    item.sharedSpaceId in memberSpaceIds) {
                                    remote.upsertDailyNote(item, current)
                                }
                            }
                            else -> throw IllegalArgumentException("Unknown sync entity: ${operation.entityType}")
                        }
                    }

                    try {
                        send(session)
                    } catch (unauthorized: ArianetHttpException) {
                        if (unauthorized.statusCode != 401) throw unauthorized
                        val refreshed = auth.refreshSession(session.refreshToken)
                            ?: throw unauthorized
                        session = refreshed
                        sessionStore.save(refreshed)
                        send(session)
                    }
                    dao.removeSyncedOperation(operation.entityType, operation.entityId)
                } catch (error: Exception) {
                    dao.recordSyncFailure(
                        operation.entityType,
                        operation.entityId,
                        error.message?.take(500)
                    )
                    return Result.retry()
                }
            }

            // Pull family-shared and personal rows after pending local edits have been pushed.
            suspend fun pull(current: ArianetSession) {
                memberSpaceIds = remote.getFamilies(current).map { it.id }.toSet()
                val selectedSpaceId = FamilyStore(applicationContext).activeSpaceId(current.userId)
                val spaceId = selectedSpaceId?.takeIf { it in memberSpaceIds }
                val accounts = remote.pullAccounts(current, spaceId)
                val transactions = remote.pullTransactions(current, spaceId)
                val tasks = remote.pullTasks(current, spaceId)
                val financeRecords = remote.pullFinanceRecords(current, spaceId)
                val dailyNotes = remote.pullSharedDailyNotes(current, spaceId)
                dao.upsertAccounts(accounts)
                dao.upsertTransactions(transactions)
                dao.upsertTasks(tasks)
                dao.upsertFinanceRecords(financeRecords)
                // Purge cached shared notes when membership/active-family access is gone.
                if (spaceId == null) dao.deleteAllSharedDailyNotes()
                else dao.deleteDailyNotesForSpace(spaceId)
                dao.upsertDailyNotes(dailyNotes)
            }

            try {
                pull(session)
            } catch (unauthorized: ArianetHttpException) {
                if (unauthorized.statusCode != 401) throw unauthorized
                val refreshed = auth.refreshSession(session.refreshToken) ?: throw unauthorized
                session = refreshed
                sessionStore.save(refreshed)
                pull(session)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object SyncScheduler {
    private const val PERIODIC_NAME = "lifemanager-periodic-sync"
    private const val IMMEDIATE_NAME = "lifemanager-immediate-sync"

    private fun networkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueueNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
