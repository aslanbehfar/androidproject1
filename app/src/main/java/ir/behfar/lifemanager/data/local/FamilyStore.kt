package ir.behfar.lifemanager.data.local

import android.content.Context

/** Stores the selected family separately for each signed-in account. */
class FamilyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("lifemanager_family", Context.MODE_PRIVATE)

    private fun idKey(userId: String) = "active_space_id_$userId"
    private fun nameKey(userId: String) = "active_family_name_$userId"

    fun activeSpaceId(userId: String): String? = prefs.getString(idKey(userId), null)
    fun activeFamilyName(userId: String): String? = prefs.getString(nameKey(userId), null)

    fun setActiveFamily(userId: String, spaceId: String, name: String) {
        prefs.edit()
            .putString(idKey(userId), spaceId)
            .putString(nameKey(userId), name)
            .apply()
    }

    fun clearActiveFamily(userId: String) {
        prefs.edit().remove(idKey(userId)).remove(nameKey(userId)).apply()
    }
}
