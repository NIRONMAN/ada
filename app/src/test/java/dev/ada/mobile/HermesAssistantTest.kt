package dev.ada.mobile

import java.net.URL
import java.net.URLStreamHandler
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class HermesAssistantTest {
    @Test
    fun sendsAdaAsTheSystemIdentityWithTheSavedConversation() = verifySystemMessage(ADA_IDENTITY, openClaw = false)

    @Test
    fun sendsCustomSystemInstructionsToOpenClaw() = verifySystemMessage("Reply as a concise planner.", openClaw = true)

    @Test
    fun sendsCustomSystemInstructionsToHermesHttp() = verifySystemMessage("Explain as a tutor.", openClaw = false)

    private fun verifySystemMessage(instruction: String, openClaw: Boolean) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"Ada"}}]}"""))
            val fixtureUrl = server.url("/v1/chat/completions").toUrl()
            val endpoint = URL(null, fixtureUrl.toString(), object : URLStreamHandler() {
                override fun openConnection(url: URL) =
                    (fixtureUrl.openConnection() as HttpsURLConnection).apply {
                        sslSocketFactory = clientTls.sslSocketFactory()
                    }
            })
            val assistant = if (openClaw) OpenClawAssistant(endpoint, "test-key", instruction)
            else HermesAssistant(endpoint, "test-key", instruction)
            val history = listOf(
                Message(Role.USER, "What is your name?"),
                Message(Role.ASSISTANT, "Wingman"),
                Message(Role.USER, "And now?"),
            )

            assertEquals("Ada", runBlocking { assistant.reply(history) })

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/chat/completions", request.path)
            val messages = JSONObject(request.body.readUtf8()).getJSONArray("messages")
            assertEquals(history.size + 1, messages.length())
            assertEquals("system", messages.getJSONObject(0).getString("role"))
            assertEquals(instruction, messages.getJSONObject(0).getString("content"))
            history.forEachIndexed { index, message ->
                val sent = messages.getJSONObject(index + 1)
                assertEquals(message.role.wireName, sent.getString("role"))
                assertEquals(message.text, sent.getString("content"))
            }
        }
    }
}
