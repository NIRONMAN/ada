package dev.ada.mobile

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONArray
import org.json.JSONObject

internal class OpenClawIdentity(seed: ByteArray) {
    private val privateKey = Ed25519PrivateKeyParameters(seed)
    private val publicKey = privateKey.generatePublicKey().encoded
    private val deviceId = MessageDigest.getInstance("SHA-256").digest(publicKey)
        .joinToString("") { "%02x".format(it) }

    fun connectParams(token: String, nonce: String, timestamp: Long): JSONObject {
        val payload = listOf(
            "v3", deviceId, clientId, clientMode, "operator", scopes.joinToString(","),
            timestamp.toString(), token, nonce, "android", "android",
        ).joinToString("|").toByteArray(Charsets.UTF_8)
        val signature = Ed25519Signer().apply {
            init(true, privateKey)
            update(payload, 0, payload.size)
        }.generateSignature()
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return JSONObject()
            .put("minProtocol", 4).put("maxProtocol", 4)
            .put("client", JSONObject().put("id", clientId).put("mode", clientMode)
                .put("displayName", "Ada").put("version", "ada-0.2.0")
                .put("platform", "android").put("deviceFamily", "android"))
            .put("role", "operator").put("scopes", JSONArray(scopes))
            .put("caps", JSONArray(listOf("tool-events", "chat-only-assistant-text", "model-selection-policy", "no-question-input")))
            .put("auth", JSONObject().put("token", token))
            .put("device", JSONObject().put("id", deviceId).put("publicKey", encoder.encodeToString(publicKey))
                .put("signature", encoder.encodeToString(signature)).put("signedAt", timestamp).put("nonce", nonce))
    }

    companion object {
        private const val clientId = "openclaw-android"
        private const val clientMode = "ui"
        val scopes = listOf("operator.read", "operator.write")

        fun generate() = OpenClawIdentity(newSeed())

        private fun newSeed() = ByteArray(Ed25519PrivateKeyParameters.KEY_SIZE).also(SecureRandom()::nextBytes)

        @Synchronized
        fun load(context: Context): OpenClawIdentity {
            // This pairing key is private to the app installation and excluded from Android backup.
            val file = AtomicFile(File(context.noBackupFilesDir, "openclaw-device-key"))
            val seed = try {
                file.readFully()
            } catch (_: FileNotFoundException) {
                val generated = newSeed()
                val stream = file.startWrite()
                try {
                    stream.write(generated)
                    file.finishWrite(stream)
                } catch (failure: Exception) {
                    file.failWrite(stream)
                    throw failure
                }
                generated
            }
            return OpenClawIdentity(seed)
        }
    }
}
