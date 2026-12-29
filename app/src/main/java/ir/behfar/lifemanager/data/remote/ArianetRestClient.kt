package ir.behfar.lifemanager.data.remote

import ir.behfar.lifemanager.data.local.AccountEntity
import ir.behfar.lifemanager.data.local.FinanceRecordEntity
import ir.behfar.lifemanager.data.local.LifestyleRecordEntity
import ir.behfar.lifemanager.data.local.DailyNoteEntity
import ir.behfar.lifemanager.data.local.TaskEntity
import ir.behfar.lifemanager.data.local.TransactionEntity
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

class ArianetHttpException(val statusCode: Int, message: String) : IOException(message)

data class FamilyInfo(val id: String, val name: String, val role: String)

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

    fun upsertFinanceRecord(value: FinanceRecordEntity, session: ArianetSession) =
        upsert("finance_records", financeRecordJson(value), session)

    fun upsertLifestyleRecord(value: LifestyleRecordEntity, session: ArianetSession) =
        upsert("lifestyle_records", lifestyleRecordJson(value), session)

    fun upsertDailyNote(value: DailyNoteEntity, session: ArianetSession) {
        val spaceId = value.sharedSpaceId
            ?: throw IllegalArgumentException("Personal notes must remain on this device.")
        val payload = JSONObject()
            .put("id", value.id)
            .put("owner_id", value.userId)
            .put("shared_space_id", spaceId)
            .put("date_key", value.dateKey)
            .put("content", value.content)
            .put("updated_at", iso(value.updatedAt))
            .put("deleted_at", if (value.isDeleted) iso(value.updatedAt) else JSONObject.NULL)
        val request = Request.Builder()
            .url("${ArianetConfig.BASE_URL}/rest/v1/daily_notes?on_conflict=id")
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Content-Type", "application/json")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        execute(request)
    }

    fun pullLifestyleRecords(session: ArianetSession): List<LifestyleRecordEntity> =
        getOwnerRows("lifestyle_records", session).let { rows ->
            (0 until rows.length()).mapNotNull { i ->
                val j = rows.optJSONObject(i) ?: return@mapNotNull null
                LifestyleRecordEntity(
                    id = j.optString("id"),
                    userId = j.optString("owner_id"),
                    module = j.optString("module"),
                    recordType = j.optString("record_type"),
                    title = j.optString("title"),
                    value = if (j.isNull("value")) null else j.optDouble("value"),
                    unit = j.optString("unit"),
                    details = j.optString("details"),
                    eventAt = epoch(j.optString("event_at")),
                    reminderAt = nullableString(j, "reminder_at")?.let(::epoch),
                    updatedAt = epoch(j.optString("updated_at")),
                    isDeleted = !j.isNull("deleted_at")
                )
            }
        }

    fun pullSharedDailyNotes(session: ArianetSession, spaceId: String?): List<DailyNoteEntity> {
        if (spaceId.isNullOrBlank()) return emptyList()
        val url = (ArianetConfig.BASE_URL + "/rest/v1/daily_notes").toHttpUrl().newBuilder()
            .addQueryParameter("select", "*")
            .addQueryParameter("shared_space_id", "eq.$spaceId")
        val request = Request.Builder()
            .url(url.build())
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .get()
            .build()
        val rows = executeJson(request) as? JSONArray ?: JSONArray()
        return (0 until rows.length()).mapNotNull { i ->
            val j = rows.optJSONObject(i) ?: return@mapNotNull null
            DailyNoteEntity(
                id = j.optString("id"),
                userId = j.optString("owner_id"),
                sharedSpaceId = nullableString(j, "shared_space_id"),
                dateKey = j.optString("date_key"),
                content = j.optString("content"),
                updatedAt = epoch(j.optString("updated_at")),
                isDeleted = !j.isNull("deleted_at")
            )
        }
    }

    fun upsertProfile(session: ArianetSession, displayName: String) {
        val payload = JSONObject()
            .put("id", session.userId)
            .put("display_name", displayName.ifBlank { session.email?.substringBefore("@").orEmpty() })
        val request = Request.Builder()
            .url("${ArianetConfig.BASE_URL}/rest/v1/profiles?on_conflict=id")
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Content-Type", "application/json")
            .header("Prefer", "resolution=ignore-duplicates,return=minimal")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        execute(request)
    }

    fun createFamily(name: String, session: ArianetSession): FamilyInfo {
        val result = rpc("create_family", JSONObject().put("p_name", name), session) as? JSONObject
            ?: throw IOException("پاسخ ساخت خانواده معتبر نیست.")
        return FamilyInfo(
            id = result.getString("space_id"),
            name = result.optString("family_name", name),
            role = "owner"
        ).also {
            lastCreatedInviteCode = result.optString("invite_code").takeIf { it.isNotBlank() }
        }
    }

    @Volatile
    var lastCreatedInviteCode: String? = null
        private set

    fun joinFamily(code: String, session: ArianetSession): String {
        val result = rpc("join_family", JSONObject().put("p_code", code.trim()), session)
        return result.toString().trim('"')
    }

    fun createFamilyInvite(spaceId: String, session: ArianetSession): String {
        val result = rpc(
            "create_family_invite",
            JSONObject().put("p_space_id", spaceId).put("p_expires_in_days", 14),
            session
        )
        return result.toString().trim('"')
    }

    fun getFamilies(session: ArianetSession): List<FamilyInfo> {
        val result = rpc("get_my_families", JSONObject(), session) as? JSONArray
            ?: return emptyList()
        return (0 until result.length()).mapNotNull { index ->
            val item = result.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("space_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            FamilyInfo(id, item.optString("family_name"), item.optString("member_role"))
        }
    }

    fun pullAccounts(session: ArianetSession, spaceId: String?): List<AccountEntity> =
        getRows("accounts", session, spaceId).let { rows ->
            (0 until rows.length()).mapNotNull { i ->
                val j = rows.optJSONObject(i) ?: return@mapNotNull null
                AccountEntity(
                    id = j.optString("id"),
                    userId = j.optString("owner_id"),
                    name = j.optString("name"),
                    accountType = j.optString("account_type", "cash"),
                    openingBalanceToman = j.optLong("opening_balance_toman"),
                    currency = j.optString("currency", "TOMAN"),
                    note = j.optString("note"),
                    updatedAt = epoch(j.optString("updated_at")),
                    isDeleted = !j.isNull("deleted_at"),
                    sharedSpaceId = nullableString(j, "shared_space_id")
                )
            }
        }

    fun pullTransactions(session: ArianetSession, spaceId: String?): List<TransactionEntity> =
        getRows("transactions", session, spaceId).let { rows ->
            (0 until rows.length()).mapNotNull { i ->
                val j = rows.optJSONObject(i) ?: return@mapNotNull null
                TransactionEntity(
                    id = j.optString("id"),
                    userId = j.optString("owner_id"),
                    accountId = j.optString("account_id"),
                    categoryId = nullableString(j, "category_id"),
                    categoryName = j.optString("category_name", "سایر"),
                    transferGroupId = nullableString(j, "transfer_group_id"),
                    type = j.optString("transaction_type"),
                    amountToman = j.optLong("amount_toman"),
                    title = j.optString("title"),
                    note = j.optString("note"),
                    occurredAt = epoch(j.optString("occurred_at")),
                    updatedAt = epoch(j.optString("updated_at")),
                    isDeleted = !j.isNull("deleted_at"),
                    sharedSpaceId = nullableString(j, "shared_space_id")
                )
            }
        }

    fun pullFinanceRecords(session: ArianetSession, spaceId: String?): List<FinanceRecordEntity> =
        getRows("finance_records", session, spaceId).let { rows ->
            (0 until rows.length()).mapNotNull { i ->
                val j = rows.optJSONObject(i) ?: return@mapNotNull null
                FinanceRecordEntity(
                    id = j.optString("id"),
                    userId = j.optString("owner_id"),
                    recordType = j.optString("record_type"),
                    title = j.optString("title"),
                    amountToman = j.optLong("amount_toman"),
                    details = j.optString("details"),
                    dueAt = nullableString(j, "due_at")?.let(::epoch),
                    paidMonthKey = nullableString(j, "paid_month_key"),
                    updatedAt = epoch(j.optString("updated_at")),
                    isDeleted = !j.isNull("deleted_at"),
                    sharedSpaceId = nullableString(j, "shared_space_id")
                )
            }
        }

    fun pullTasks(session: ArianetSession, spaceId: String?): List<TaskEntity> =
        getRows("tasks", session, spaceId).let { rows ->
            (0 until rows.length()).mapNotNull { i ->
                val j = rows.optJSONObject(i) ?: return@mapNotNull null
                TaskEntity(
                    id = j.optString("id"),
                    userId = j.optString("owner_id"),
                    title = j.optString("title"),
                    description = j.optString("description"),
                    category = j.optString("category", "personal"),
                    priority = j.optString("priority", "normal"),
                    status = j.optString("status", "pending"),
                    assignedTo = nullableString(j, "assigned_to"),
                    dueAt = nullableString(j, "due_at")?.let(::epoch),
                    updatedAt = epoch(j.optString("updated_at")),
                    isDeleted = !j.isNull("deleted_at"),
                    sharedSpaceId = nullableString(j, "shared_space_id")
                )
            }
        }

    private fun getOwnerRows(table: String, session: ArianetSession): JSONArray {
        val url = (ArianetConfig.BASE_URL + "/rest/v1/" + table).toHttpUrl().newBuilder()
            .addQueryParameter("select", "*")
            .addQueryParameter("owner_id", "eq.${session.userId}")
        val request = Request.Builder()
            .url(url.build())
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .get()
            .build()
        return executeJson(request) as? JSONArray ?: JSONArray()
    }

    private fun getRows(table: String, session: ArianetSession, spaceId: String?): JSONArray {
        val url = (ArianetConfig.BASE_URL + "/rest/v1/" + table).toHttpUrl().newBuilder()
            .addQueryParameter("select", "*")

        if (spaceId.isNullOrBlank()) {
            url.addQueryParameter("owner_id", "eq.${session.userId}")
            url.addQueryParameter("shared_space_id", "is.null")
        } else {
            url.addQueryParameter("or", "(and(owner_id.eq.${session.userId},shared_space_id.is.null),shared_space_id.eq.$spaceId)")
        }
        val request = Request.Builder()
            .url(url.build())
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .get()
            .build()
        return executeJson(request) as? JSONArray ?: JSONArray()
    }

    private fun rpc(name: String, payload: JSONObject, session: ArianetSession): Any? {
        val request = Request.Builder()
            .url("${ArianetConfig.BASE_URL}/rest/v1/rpc/$name")
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        return executeJson(request)
    }

    private fun upsert(table: String, payload: JSONObject, session: ArianetSession) {
        val request = Request.Builder()
            .url("${ArianetConfig.BASE_URL}/rest/v1/$table?on_conflict=id")
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Content-Type", "application/json")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        execute(request)
    }

    private fun executeJson(request: Request): Any? {
        val raw = execute(request)
        if (raw.isBlank()) return null
        return try {
            when {
                raw.startsWith("[") -> JSONArray(raw)
                raw.startsWith("{") -> JSONObject(raw)
                raw.startsWith("\"") -> raw.trim('"')
                raw == "null" -> null
                else -> raw
            }
        } catch (_: Exception) { raw }
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = try {
                    val json = JSONObject(body)
                    json.optString("message").ifBlank {
                        json.optString("hint").ifBlank { "خطای همگام‌سازی (${response.code})" }
                    }
                } catch (_: Exception) { "خطای همگام‌سازی (${response.code})" }
                throw ArianetHttpException(response.code, message)
            }
            return body
        }
    }

    private fun accountJson(value: AccountEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", value.sharedSpaceId ?: JSONObject.NULL)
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
        .put("shared_space_id", value.sharedSpaceId ?: JSONObject.NULL)
        .put("account_id", value.accountId)
        .put("category_id", value.categoryId ?: JSONObject.NULL)
        .put("category_name", value.categoryName)
        .put("transfer_group_id", value.transferGroupId ?: JSONObject.NULL)
        .put("transaction_type", value.type)
        .put("amount_toman", value.amountToman)
        .put("title", value.title)
        .put("note", value.note)
        .put("occurred_at", iso(value.occurredAt))
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun financeRecordJson(value: FinanceRecordEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", value.sharedSpaceId ?: JSONObject.NULL)
        .put("record_type", value.recordType)
        .put("title", value.title)
        .put("amount_toman", value.amountToman)
        .put("details", value.details)
        .put("due_at", value.dueAt?.let(::iso) ?: JSONObject.NULL)
        .put("paid_month_key", value.paidMonthKey ?: JSONObject.NULL)
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun lifestyleRecordJson(value: LifestyleRecordEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("module", value.module)
        .put("record_type", value.recordType)
        .put("title", value.title)
        .put("value", value.value ?: JSONObject.NULL)
        .put("unit", value.unit)
        .put("details", value.details)
        .put("event_at", iso(value.eventAt))
        .put("reminder_at", value.reminderAt?.let(::iso) ?: JSONObject.NULL)
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun taskJson(value: TaskEntity) = JSONObject()
        .put("id", value.id)
        .put("owner_id", value.userId)
        .put("shared_space_id", value.sharedSpaceId ?: JSONObject.NULL)
        .put("title", value.title)
        .put("description", value.description)
        .put("category", value.category)
        .put("priority", value.priority)
        .put("status", value.status)
        .put("assigned_to", value.assignedTo ?: JSONObject.NULL)
        .put("due_at", value.dueAt?.let(::iso) ?: JSONObject.NULL)
        .put("deleted_at", if (value.isDeleted) isoNow() else JSONObject.NULL)

    private fun nullableString(json: JSONObject, key: String): String? =
        if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotBlank() }

    private fun epoch(value: String): Long =
        runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(System.currentTimeMillis())

    private fun iso(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()
    private fun isoNow(): String = Instant.now().toString()
}
