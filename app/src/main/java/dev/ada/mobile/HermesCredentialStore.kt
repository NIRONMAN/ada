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

internal class HermesCredentials(val endpoint: String, val token: String, val historyEndpoint: String? = null)

internal interface HermesCredentialStore {
    fun load(): HermesCredentials?
    fun save(credentials: HermesCredentials)
    fun clear()
}

internal class AndroidHermesCredentialStore(context: Context, backend: AssistantBackend = AssistantBackend.HERMES) : HermesCredentialStore {
    private val namespace = if (backend == AssistantBackend.HERMES) "hermes" else "openclaw"
    private val preferences = context.getSharedPreferences("${namespace}_connection", Context.MODE_PRIVATE)
    private val keyAlias = "ada.$namespace.connection"

    override fun load(): HermesCredentials? {
        val encrypted = preferences.getString("ciphertext", null) ?: return null
        val iv = preferences.getString("iv", null) ?: throw IOException("Missing credential IV")
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: throw IOException("Missing credential key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        val decrypted = cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP))
        val data = JSONObject(decrypted.toString(Charsets.UTF_8))
        return HermesCredentials(data.getString("endpoint"), data.getString("token"), data.nonEmptyString("historyEndpoint"))
    }

    override fun save(credentials: HermesCredentials) {
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(KeyGenParameterSpec.Builder(
                    keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
            }.generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val data = JSONObject().put("endpoint", credentials.endpoint).put("token", credentials.token)
            .put("historyEndpoint", credentials.historyEndpoint)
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
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
