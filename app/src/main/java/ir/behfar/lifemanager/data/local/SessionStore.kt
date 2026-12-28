package ir.behfar.lifemanager.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import ir.behfar.lifemanager.data.remote.ArianetSession
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the authentication session encrypted with an AES-GCM key held by Android Keystore.
 * Tokens are never written to preferences as plain text.
 */
class SessionStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("lifemanager_secure_session", Context.MODE_PRIVATE)

    @Synchronized
    fun save(session: ArianetSession) {
        try {
            val payload = JSONObject()
                .put("access_token", session.accessToken)
                .put("refresh_token", session.refreshToken)
                .put("user_id", session.userId)
                .put("email", session.email ?: "")
                .toString()
                .toByteArray(Charsets.UTF_8)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(payload)
            preferences.edit()
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
        } catch (error: Exception) {
            throw IllegalStateException("ذخیره امن نشست ورود انجام نشد.", error)
        }
    }

    @Synchronized
    fun load(): ArianetSession? {
        val ivText = preferences.getString(KEY_IV, null) ?: return null
        val dataText = preferences.getString(KEY_DATA, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(ivText, Base64.NO_WRAP)
            val encrypted = Base64.decode(dataText, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))
            val accessToken = json.optString("access_token").takeIf { it.isNotBlank() } ?: return null
            val userId = json.optString("user_id").takeIf { it.isNotBlank() } ?: return null
            ArianetSession(
                accessToken = accessToken,
                refreshToken = json.optString("refresh_token"),
                userId = userId,
                email = json.optString("email").takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            clear()
            null
        }
    }

    @Synchronized
    fun clear() {
        preferences.edit().clear().commit()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lifemanager_session_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_IV = "session_iv"
        const val KEY_DATA = "session_data"
    }
}
