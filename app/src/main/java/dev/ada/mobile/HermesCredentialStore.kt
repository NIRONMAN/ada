package dev.ada.mobile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal class HermesCredentials(val endpoint: String, val token: String)

internal interface HermesCredentialStore {
    fun load(): HermesCredentials?
    fun save(credentials: HermesCredentials)
    fun clear()
}

internal class AndroidHermesCredentialStore(context: Context) : HermesCredentialStore {
    private val preferences = context.getSharedPreferences("hermes_connection", Context.MODE_PRIVATE)

    override fun load(): HermesCredentials? {
        val encrypted = preferences.getString("ciphertext", null) ?: return null
        val iv = preferences.getString("iv", null) ?: throw IOException("Missing credential IV")
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: throw IOException("Missing credential key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        val decrypted = cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP))
        val data = JSONObject(decrypted.toString(Charsets.UTF_8))
        return HermesCredentials(data.getString("endpoint"), data.getString("token"))
    }

    override fun save(credentials: HermesCredentials) {
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(KeyGenParameterSpec.Builder(
                    KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
            }.generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val data = JSONObject().put("endpoint", credentials.endpoint).put("token", credentials.token)
        val encrypted = cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8))
        val saved = preferences.edit()
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
        if (!saved) throw IOException("Could not save Hermes credentials")
    }

    override fun clear() {
        if (!preferences.edit().clear().commit()) throw IOException("Could not remove Hermes credentials")
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val KEY_ALIAS = "ada.hermes.connection"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
