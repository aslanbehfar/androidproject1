package ir.behfar.lifemanager.data.local

import android.content.Context

/** Stores only the selected family scope; authentication tokens remain in SessionStore. */
class FamilyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("lifemanager_family", Context.MODE_PRIVATE)

    fun activeSpaceId(): String? = prefs.getString("active_space_id", null)
    fun activeFamilyName(): String? = prefs.getString("active_family_name", null)

    fun setActiveFamily(spaceId: String, name: String) {
        prefs.edit()
            .putString("active_space_id", spaceId)
            .putString("active_family_name", name)
            .apply()
    }

    fun clearActiveFamily() {
        prefs.edit().remove("active_space_id").remove("active_family_name").apply()
    }
}
