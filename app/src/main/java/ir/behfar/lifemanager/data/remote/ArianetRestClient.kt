package ir.behfar.lifemanager.data.remote

import ir.behfar.lifemanager.data.local.AccountEntity
import ir.behfar.lifemanager.data.local.TaskEntity
import ir.behfar.lifemanager.data.local.TransactionEntity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

class ArianetHttpException(
    val statusCode: Int,
    message: String
) : IOException(message)

/** Authenticated PostgREST client. RLS remains the final authority for every row. */
class ArianetRestClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun upsertAccount(value: AccountEntity, session: ArianetSession) =
        upsert("accounts", accountJson(value), session)

    fun upsertTransaction(value: TransactionEntity, session: ArianetSession) =
        upsert("transactions", transactionJson(value), session)

    fun upsertTask(value: TaskEntity, session: ArianetSession) =
        upsert("tasks", taskJson(value), session)

    private fun upsert(table: String, payload: JSONObject, session: ArianetSession) {
        val request = Request.Builder()
            .url("${ArianetConfig.BASE_URL}/rest/v1/$table?on_conflict=id")
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Content-Type", "application/json")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(payload.toString().toRequestBody(jsonType))
            .build()

        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val body = response.body?.string().orEmpty()
                val message = try {
                    val json = JSONObject(body)
                    json.optString("message").ifBlank {
                        json.optString("hint").ifBlank { "خطای همگام‌سازی (${response.code})" }
                    }
                } catch (_: Exception) {
                    "خطای همگام‌سازی (${response.code})"
                }
                throw ArianetHttpException(response.code, message)
            }
        }
    }

    private fun accountJson(value: AccountEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", JSONObject.NULL)
        .put("name", value.name)
        .put("account_type", value.accountType)
        .put("opening_balance_toman", value.openingBalanceToman)
        .put("currency", value.currency)
        .put("note", value.note)
        .put("is_archived", false)
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun transactionJson(value: TransactionEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", JSONObject.NULL)
        .put("account_id", value.accountId)
        .put("category_id", value.categoryId ?: JSONObject.NULL)
        .put("transaction_type", value.type)
        .put("amount_toman", value.amountToman)
        .put("title", value.title)
        .put("note", value.note)
        .put("occurred_at", iso(value.occurredAt))
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun taskJson(value: TaskEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", JSONObject.NULL)
        .put("title", value.title)
        .put("description", value.description)
        .put("category", value.category)
        .put("priority", value.priority)
        .put("status", value.status)
        .put("assigned_to", value.assignedTo ?: JSONObject.NULL)
        .put("due_at", value.dueAt?.let(::iso) ?: JSONObject.NULL)
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun iso(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()
    private fun isoNow(): String = Instant.now().toString()
}
