package ir.behfar.lifemanager.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import ir.behfar.lifemanager.data.remote.SyncScheduler
import java.util.UUID

@Entity(
    tableName = "accounts",
    indices = [Index("userId"), Index("updatedAt")]
)
data class AccountEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val name: String,
    val accountType: String = "cash",
    val openingBalanceToman: Long = 0,
    val currency: String = "TOMAN",
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val sharedSpaceId: String? = null
)

@Entity(
    tableName = "transactions",
    indices = [Index("userId"), Index("accountId"), Index("occurredAt"), Index("updatedAt"), Index("transferGroupId")]
)
data class TransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val accountId: String,
    val categoryId: String? = null,
    val categoryName: String = "سایر",
    val transferGroupId: String? = null,
    val type: String,
    val amountToman: Long,
    val title: String,
    val note: String = "",
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val sharedSpaceId: String? = null
)

@Entity(
    tableName = "tasks",
    indices = [Index("userId"), Index("dueAt"), Index("updatedAt")]
)
data class TaskEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val title: String,
    val description: String = "",
    val category: String = "personal",
    val priority: String = "normal",
    val status: String = "pending",
    val assignedTo: String? = null,
    val dueAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val sharedSpaceId: String? = null
)

@Entity(
    tableName = "finance_records",
    indices = [Index("userId"), Index("recordType"), Index("updatedAt")]
)
data class FinanceRecordEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val recordType: String,
    val title: String,
    val amountToman: Long,
    val details: String = "",
    val dueAt: Long? = null,
    val paidMonthKey: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val sharedSpaceId: String? = null
)


@Entity(tableName = "lifestyle_records", indices = [Index("userId"), Index("module"), Index("recordType"), Index("updatedAt")])
data class LifestyleRecordEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val module: String,
    val recordType: String,
    val title: String,
    val value: Double? = null,
    val unit: String = "",
    val details: String = "",
    val targetValue: Double? = null,
    val lastCompletedDateKey: String? = null,
    val eventAt: Long = System.currentTimeMillis(),
    val reminderAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "daily_notes",
    indices = [Index("userId"), Index("sharedSpaceId"), Index("dateKey"), Index("updatedAt")]
)
data class DailyNoteEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val sharedSpaceId: String? = null,
    val dateKey: String,
    val content: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "sync_queue",
    primaryKeys = ["entityType", "entityId"],
    indices = [Index("queuedAt")]
)
data class SyncOperationEntity(
    val entityType: String,
    val entityId: String,
    val operation: String,
    val queuedAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val lastError: String? = null
)

@Dao
interface LifeManagerDao {
    @Upsert
    suspend fun upsertAccount(account: AccountEntity)

    @Upsert
    suspend fun upsertTransaction(transaction: TransactionEntity)

    @Upsert
    suspend fun upsertTask(task: TaskEntity)

    @Upsert
    suspend fun enqueue(operation: SyncOperationEntity)

    @Upsert
    suspend fun upsertFinanceRecord(record: FinanceRecordEntity)

    @Query("SELECT * FROM finance_records WHERE id = :id LIMIT 1")
    suspend fun getFinanceRecordById(id: String): FinanceRecordEntity?

    @Query("SELECT * FROM finance_records WHERE userId = :userId AND isDeleted = 0")
    suspend fun getFinanceRecordsForUser(userId: String): List<FinanceRecordEntity>

    @Query("UPDATE finance_records SET sharedSpaceId = :spaceId, updatedAt = :updatedAt WHERE userId = :userId AND sharedSpaceId IS NULL AND isDeleted = 0")
    suspend fun moveFinanceRecordsToFamily(userId: String, spaceId: String, updatedAt: Long)

    @Query("SELECT * FROM finance_records WHERE recordType = :recordType AND isDeleted = 0 AND ((userId = :userId AND sharedSpaceId IS NULL) OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)) ORDER BY updatedAt DESC")
    fun observeFinanceRecords(userId: String, recordType: String, spaceId: String?): Flow<List<FinanceRecordEntity>>

    @Query("UPDATE finance_records SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markFinanceRecordDeleted(id: String, updatedAt: Long)

    @Query("UPDATE transactions SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id OR (:groupId IS NOT NULL AND transferGroupId = :groupId)")
    suspend fun markTransactionDeleted(id: String, groupId: String?, updatedAt: Long)

    @Query("SELECT * FROM transactions WHERE transferGroupId = :groupId AND isDeleted = 0")
    suspend fun getTransactionsByTransferGroup(groupId: String): List<TransactionEntity>

    @Upsert
    suspend fun upsertFinanceRecords(items: List<FinanceRecordEntity>)

    @Upsert
    suspend fun upsertLifestyleRecord(record: LifestyleRecordEntity)

    @Query("SELECT * FROM lifestyle_records WHERE id = :id LIMIT 1")
    suspend fun getLifestyleRecordById(id: String): LifestyleRecordEntity?

    @Upsert
    suspend fun upsertLifestyleRecords(items: List<LifestyleRecordEntity>)

    @Query("SELECT * FROM lifestyle_records WHERE userId = :userId AND module = :module AND isDeleted = 0 ORDER BY eventAt DESC")
    fun observeLifestyleRecords(userId: String, module: String): Flow<List<LifestyleRecordEntity>>

    @Query("UPDATE lifestyle_records SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markLifestyleRecordDeleted(id: String, updatedAt: Long)

    @Upsert
    suspend fun upsertDailyNote(note: DailyNoteEntity)

    @Query("SELECT * FROM daily_notes WHERE id = :id LIMIT 1")
    suspend fun getDailyNoteById(id: String): DailyNoteEntity?

    @Query("UPDATE daily_notes SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markDailyNoteDeleted(id: String, updatedAt: Long)

    @Query("DELETE FROM daily_notes WHERE sharedSpaceId = :spaceId")
    suspend fun deleteDailyNotesForSpace(spaceId: String)

    @Query("DELETE FROM daily_notes WHERE sharedSpaceId IS NOT NULL")
    suspend fun deleteAllSharedDailyNotes()

    @Upsert
    suspend fun upsertDailyNotes(items: List<DailyNoteEntity>)

    @Query("""
        SELECT * FROM daily_notes
        WHERE dateKey = :dateKey AND (
            (:spaceId IS NULL AND userId = :userId AND sharedSpaceId IS NULL)
            OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)
        )
        ORDER BY updatedAt DESC LIMIT 1
    """)
    fun observeDailyNote(userId: String, dateKey: String, spaceId: String?): Flow<DailyNoteEntity?>

    @Query("""
        SELECT * FROM daily_notes
        WHERE (userId = :userId AND sharedSpaceId IS NULL)
           OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)
        ORDER BY dateKey
    """)
    fun observeDailyNotes(userId: String, spaceId: String?): Flow<List<DailyNoteEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: String): AccountEntity?

    @Query("UPDATE accounts SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markAccountDeleted(id: String, updatedAt: Long)

    @Query("SELECT * FROM accounts WHERE userId = :userId AND isDeleted = 0")
    suspend fun getAccountsForUser(userId: String): List<AccountEntity>

    @Query("UPDATE accounts SET sharedSpaceId = :spaceId, updatedAt = :updatedAt WHERE userId = :userId AND sharedSpaceId IS NULL AND isDeleted = 0")
    suspend fun moveAccountsToFamily(userId: String, spaceId: String, updatedAt: Long)

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE userId = :userId AND isDeleted = 0")
    suspend fun getTransactionsForUser(userId: String): List<TransactionEntity>

    @Query("UPDATE transactions SET sharedSpaceId = :spaceId, updatedAt = :updatedAt WHERE userId = :userId AND sharedSpaceId IS NULL AND isDeleted = 0")
    suspend fun moveTransactionsToFamily(userId: String, spaceId: String, updatedAt: Long)

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE userId = :userId AND category = 'shared' AND isDeleted = 0")
    suspend fun getSharedTasksForUser(userId: String): List<TaskEntity>

    @Query("UPDATE tasks SET sharedSpaceId = :spaceId, updatedAt = :updatedAt WHERE userId = :userId AND category = 'shared' AND sharedSpaceId IS NULL AND isDeleted = 0")
    suspend fun moveSharedTasksToFamily(userId: String, spaceId: String, updatedAt: Long)

    @Query("SELECT * FROM accounts WHERE isDeleted = 0 AND ((userId = :userId AND sharedSpaceId IS NULL) OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)) ORDER BY name")
    fun observeAccounts(userId: String, spaceId: String?): Flow<List<AccountEntity>>

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND ((userId = :userId AND sharedSpaceId IS NULL) OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)) ORDER BY occurredAt DESC")
    fun observeTransactions(userId: String, spaceId: String?): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM tasks WHERE isDeleted = 0 AND ((userId = :userId AND sharedSpaceId IS NULL) OR (:spaceId IS NOT NULL AND sharedSpaceId = :spaceId)) ORDER BY dueAt")
    fun observeTasks(userId: String, spaceId: String?): Flow<List<TaskEntity>>

    @Upsert
    suspend fun upsertAccounts(items: List<AccountEntity>)

    @Upsert
    suspend fun upsertTransactions(items: List<TransactionEntity>)

    @Upsert
    suspend fun upsertTasks(items: List<TaskEntity>)

    @Query("UPDATE tasks SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markTaskDeleted(id: String, updatedAt: Long)

    @Query("SELECT * FROM sync_queue ORDER BY queuedAt LIMIT :limit")
    suspend fun getPendingOperations(limit: Int = 100): List<SyncOperationEntity>

    @Query("DELETE FROM sync_queue WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun removeSyncedOperation(entityType: String, entityId: String)

    @Query("""
        UPDATE sync_queue
        SET attempts = attempts + 1, lastError = :error
        WHERE entityType = :entityType AND entityId = :entityId
    """)
    suspend fun recordSyncFailure(entityType: String, entityId: String, error: String?)
}

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        TaskEntity::class,
        SyncOperationEntity::class,
        DailyNoteEntity::class,
        FinanceRecordEntity::class,
        LifestyleRecordEntity::class
    ],
    version = 11,
    exportSchema = true
)
abstract class LifeManagerDatabase : RoomDatabase() {
    abstract fun lifeManagerDao(): LifeManagerDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS daily_notes (userId TEXT NOT NULL, dateKey TEXT NOT NULL, content TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(userId, dateKey))""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_notes_dateKey ON daily_notes(dateKey)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS finance_records (id TEXT NOT NULL PRIMARY KEY, userId TEXT NOT NULL, recordType TEXT NOT NULL, title TEXT NOT NULL, amountToman INTEGER NOT NULL, details TEXT NOT NULL, dueAt INTEGER, updatedAt INTEGER NOT NULL, isDeleted INTEGER NOT NULL)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_finance_records_userId ON finance_records(userId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_finance_records_recordType ON finance_records(recordType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_finance_records_updatedAt ON finance_records(updatedAt)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE finance_records ADD COLUMN paidMonthKey TEXT")
            }
        }


        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS lifestyle_records (id TEXT NOT NULL PRIMARY KEY, userId TEXT NOT NULL, module TEXT NOT NULL, recordType TEXT NOT NULL, title TEXT NOT NULL, value REAL, unit TEXT NOT NULL, details TEXT NOT NULL, eventAt INTEGER NOT NULL, reminderAt INTEGER, updatedAt INTEGER NOT NULL, isDeleted INTEGER NOT NULL)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lifestyle_records_userId ON lifestyle_records(userId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lifestyle_records_module ON lifestyle_records(module)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lifestyle_records_recordType ON lifestyle_records(recordType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lifestyle_records_updatedAt ON lifestyle_records(updatedAt)")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN sharedSpaceId TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN sharedSpaceId TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN sharedSpaceId TEXT")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE finance_records ADD COLUMN sharedSpaceId TEXT")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN categoryName TEXT NOT NULL DEFAULT 'سایر'")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN transferGroupId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_transferGroupId ON transactions(transferGroupId)")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lifestyle_records ADD COLUMN targetValue REAL")
                db.execSQL("ALTER TABLE lifestyle_records ADD COLUMN lastCompletedDateKey TEXT")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE daily_notes_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        sharedSpaceId TEXT,
                        dateKey TEXT NOT NULL,
                        content TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        isDeleted INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO daily_notes_new (id, userId, sharedSpaceId, dateKey, content, updatedAt, isDeleted)
                    SELECT lower(hex(randomblob(16))), userId, NULL, dateKey, content, updatedAt, 0
                    FROM daily_notes
                """.trimIndent())
                db.execSQL("DROP TABLE daily_notes")
                db.execSQL("ALTER TABLE daily_notes_new RENAME TO daily_notes")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_notes_userId ON daily_notes(userId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_notes_sharedSpaceId ON daily_notes(sharedSpaceId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_notes_dateKey ON daily_notes(dateKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_notes_updatedAt ON daily_notes(updatedAt)")
                // Old versions queued personal notes and lifestyle records for cloud upload.
                // Those records are private/local-only under the current privacy policy.
                db.execSQL("DELETE FROM sync_queue WHERE entityType IN ('daily_note', 'lifestyle_record')")
            }
        }

        @Volatile
        private var INSTANCE: LifeManagerDatabase? = null

        fun getInstance(context: Context): LifeManagerDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LifeManagerDatabase::class.java,
                    "lifemanager.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11).build().also { INSTANCE = it }
            }
    }
}

/**
 * Local-first writes: the change and its sync-queue record are committed
 * atomically. The remote worker consumes the queue when an authenticated Arianet
 * session is available and network connectivity is restored.
 */
class LifeManagerRepository(
    private val database: LifeManagerDatabase,
    context: Context
) {
    private val dao = database.lifeManagerDao()
    private val appContext = context.applicationContext

    suspend fun saveAccount(account: AccountEntity) {
        database.withTransaction {
            dao.upsertAccount(account.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("account", account.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun deleteAccount(account: AccountEntity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.markAccountDeleted(account.id, now)
            dao.enqueue(SyncOperationEntity("account", account.id, "upsert", queuedAt = now))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun saveTransaction(transaction: TransactionEntity) {
        require(transaction.amountToman > 0) { "Transaction amount must be positive." }
        require(transaction.type == "income" || transaction.type == "expense") {
            "Transaction type must be income or expense. Use saveTransfer for transfers."
        }
        database.withTransaction {
            dao.upsertTransaction(transaction.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("transaction", transaction.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun saveTransfer(outgoing: TransactionEntity, incoming: TransactionEntity) {
        require(outgoing.amountToman > 0 && incoming.amountToman == outgoing.amountToman) {
            "Transfer legs must have the same positive amount."
        }
        require(outgoing.type == "transfer_out" && incoming.type == "transfer_in") {
            "Invalid transfer direction."
        }
        require(outgoing.transferGroupId != null && outgoing.transferGroupId == incoming.transferGroupId) {
            "Transfer group is required."
        }
        require(outgoing.accountId != incoming.accountId) { "Source and destination accounts must differ." }
        require(outgoing.userId == incoming.userId) { "Transfer owner must be the same." }
        require(outgoing.sharedSpaceId == incoming.sharedSpaceId) { "Both accounts must belong to the same space." }
        val sourceAccount = dao.getAccountById(outgoing.accountId)
            ?: throw IllegalArgumentException("Source account not found.")
        val destinationAccount = dao.getAccountById(incoming.accountId)
            ?: throw IllegalArgumentException("Destination account not found.")
        require(!sourceAccount.isDeleted && !destinationAccount.isDeleted) { "Deleted accounts cannot be used for transfers." }
        require(sourceAccount.sharedSpaceId == outgoing.sharedSpaceId && destinationAccount.sharedSpaceId == incoming.sharedSpaceId) {
            "Transfer account scope does not match the transaction."
        }
        if (outgoing.sharedSpaceId == null) {
            require(sourceAccount.userId == outgoing.userId && destinationAccount.userId == outgoing.userId) {
                "Private transfers must use accounts owned by the current user."
            }
        }
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.upsertTransaction(outgoing.copy(updatedAt = now, categoryName = "انتقال وجه"))
            dao.enqueue(SyncOperationEntity("transaction", outgoing.id, "upsert", queuedAt = now))
            dao.upsertTransaction(incoming.copy(updatedAt = now, categoryName = "انتقال وجه"))
            dao.enqueue(SyncOperationEntity("transaction", incoming.id, "upsert", queuedAt = now))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun saveFinanceRecord(record: FinanceRecordEntity) {
        require(record.amountToman >= 0) { "Amount cannot be negative." }
        database.withTransaction {
            dao.upsertFinanceRecord(record.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("finance_record", record.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun deleteFinanceRecord(record: FinanceRecordEntity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.markFinanceRecordDeleted(record.id, now)
            dao.enqueue(SyncOperationEntity("finance_record", record.id, "upsert", queuedAt = now))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun moveFinancialDataToFamily(userId: String, spaceId: String) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.moveAccountsToFamily(userId, spaceId, now)
            dao.moveTransactionsToFamily(userId, spaceId, now)
            dao.moveFinanceRecordsToFamily(userId, spaceId, now)
            dao.moveSharedTasksToFamily(userId, spaceId, now)
            dao.getAccountsForUser(userId).forEach { dao.enqueue(SyncOperationEntity("account", it.id, "upsert", queuedAt = now)) }
            dao.getTransactionsForUser(userId).forEach { dao.enqueue(SyncOperationEntity("transaction", it.id, "upsert", queuedAt = now)) }
            dao.getFinanceRecordsForUser(userId).forEach { dao.enqueue(SyncOperationEntity("finance_record", it.id, "upsert", queuedAt = now)) }
            dao.getSharedTasksForUser(userId).forEach { dao.enqueue(SyncOperationEntity("task", it.id, "upsert", queuedAt = now)) }
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun deleteTransaction(transaction: TransactionEntity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val paired = transaction.transferGroupId?.let { dao.getTransactionsByTransferGroup(it) }.orEmpty()
            val affected = if (paired.isEmpty()) listOf(transaction) else paired
            dao.markTransactionDeleted(transaction.id, transaction.transferGroupId, now)
            affected.forEach { dao.enqueue(SyncOperationEntity("transaction", it.id, "upsert", queuedAt = now)) }
        }
        SyncScheduler.enqueueNow(appContext)
    }

    fun observeFinanceRecords(userId: String, recordType: String, spaceId: String? = null) = dao.observeFinanceRecords(userId, recordType, spaceId)

    suspend fun saveTask(task: TaskEntity) {
        database.withTransaction {
            dao.upsertTask(task.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("task", task.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun deleteTask(task: TaskEntity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.markTaskDeleted(task.id, now)
            dao.enqueue(SyncOperationEntity("task", task.id, "upsert", queuedAt = now))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    // Vehicle and health/lifestyle data are private and remain local-only.
    suspend fun saveLifestyleRecord(record: LifestyleRecordEntity) {
        dao.upsertLifestyleRecord(record.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteLifestyleRecord(record: LifestyleRecordEntity) {
        dao.markLifestyleRecordDeleted(record.id, System.currentTimeMillis())
    }

    fun observeLifestyleRecords(userId: String, module: String) = dao.observeLifestyleRecords(userId, module)

    suspend fun saveDailyNote(note: DailyNoteEntity) {
        val updated = note.copy(updatedAt = System.currentTimeMillis())
        database.withTransaction {
            dao.upsertDailyNote(updated)
            if (updated.sharedSpaceId != null) {
                dao.enqueue(SyncOperationEntity("daily_note", updated.id, "upsert"))
            } else {
                // A personal note must never remain queued for remote upload.
                dao.removeSyncedOperation("daily_note", updated.id)
            }
        }
        if (updated.sharedSpaceId != null) SyncScheduler.enqueueNow(appContext)
    }

    suspend fun deleteDailyNote(note: DailyNoteEntity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.markDailyNoteDeleted(note.id, now)
            if (note.sharedSpaceId != null) {
                dao.enqueue(SyncOperationEntity("daily_note", note.id, "upsert", queuedAt = now))
            } else {
                dao.removeSyncedOperation("daily_note", note.id)
            }
        }
        if (note.sharedSpaceId != null) SyncScheduler.enqueueNow(appContext)
    }

    fun observeDailyNote(userId: String, dateKey: String, spaceId: String? = null) =
        dao.observeDailyNote(userId, dateKey, spaceId)
    fun observeDailyNotes(userId: String, spaceId: String? = null) =
        dao.observeDailyNotes(userId, spaceId)

    fun observeAccounts(userId: String, spaceId: String? = null) = dao.observeAccounts(userId, spaceId)
    fun observeTransactions(userId: String, spaceId: String? = null) = dao.observeTransactions(userId, spaceId)
    fun observeTasks(userId: String, spaceId: String? = null) = dao.observeTasks(userId, spaceId)
}
