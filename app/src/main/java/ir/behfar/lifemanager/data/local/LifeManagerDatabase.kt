package ir.behfar.lifemanager.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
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
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "transactions",
    indices = [Index("userId"), Index("accountId"), Index("occurredAt"), Index("updatedAt")]
)
data class TransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val accountId: String,
    val categoryId: String? = null,
    val type: String,
    val amountToman: Long,
    val title: String,
    val note: String = "",
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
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

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: String): AccountEntity?

    @Query("UPDATE accounts SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markAccountDeleted(id: String, updatedAt: Long)

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): TransactionEntity?

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): TaskEntity?

    @Query("SELECT * FROM accounts WHERE userId = :userId AND isDeleted = 0 ORDER BY name")
    fun observeAccounts(userId: String): Flow<List<AccountEntity>>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND isDeleted = 0 ORDER BY occurredAt DESC")
    fun observeTransactions(userId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM tasks WHERE userId = :userId AND isDeleted = 0 ORDER BY dueAt")
    fun observeTasks(userId: String): Flow<List<TaskEntity>>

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
        SyncOperationEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LifeManagerDatabase : RoomDatabase() {
    abstract fun lifeManagerDao(): LifeManagerDao

    companion object {
        @Volatile
        private var INSTANCE: LifeManagerDatabase? = null

        fun getInstance(context: Context): LifeManagerDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LifeManagerDatabase::class.java,
                    "lifemanager.db"
                ).build().also { INSTANCE = it }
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
            "Transaction type must be income or expense."
        }
        database.withTransaction {
            dao.upsertTransaction(transaction.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("transaction", transaction.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    suspend fun saveTask(task: TaskEntity) {
        database.withTransaction {
            dao.upsertTask(task.copy(updatedAt = System.currentTimeMillis()))
            dao.enqueue(SyncOperationEntity("task", task.id, "upsert"))
        }
        SyncScheduler.enqueueNow(appContext)
    }

    fun observeAccounts(userId: String) = dao.observeAccounts(userId)
    fun observeTransactions(userId: String) = dao.observeTransactions(userId)
    fun observeTasks(userId: String) = dao.observeTasks(userId)
}
