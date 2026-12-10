package dev.ada.mobile

import java.io.IOException
import java.util.Locale
import org.json.JSONException
import org.json.JSONObject

internal data class HermesHistoryChat(
    val id: String,
    val title: String,
    val source: String,
    val gatewayIds: Set<String>,
)

internal data class HermesHistoryPage(val chats: List<HermesHistoryChat>, val nextCursor: String?)

internal data class HermesTranscriptPage(
    val messages: List<Message>,
    val nextCursor: String?,
    val reset: Boolean,
)

internal class HermesHistoryUnsupported : IOException()

internal fun parseHermesHistoryPage(result: JSONObject): HermesHistoryPage {
    val rows = result.getJSONArray("sessions")
    val chats = buildList {
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            val id = row.nonEmptyString("session_id") ?: row.nonEmptyString("id")
                ?: throw JSONException("Missing Hermes session ID")
            add(HermesHistoryChat(
                id = id,
                title = row.nonEmptyString("title") ?: row.nonEmptyString("preview") ?: "Untitled chat",
                source = sourceLabel(row.nonEmptyString("source")),
                gatewayIds = setOfNotNull(
                    id, row.nonEmptyString("id"), row.nonEmptyString("resolved_id"),
                    row.nonEmptyString("lineage_root_id"), row.nonEmptyString("stored_session_id"),
                ),
            ))
        }
    }
    return HermesHistoryPage(chats, result.historyCursor())
}

internal fun parseHermesTranscriptPage(result: JSONObject): HermesTranscriptPage {
    val rows = result.getJSONArray("rows")
    val messages = buildList {
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            if (row.optString("row_kind") != "message") continue
            val role = when (row.optString("role")) {
                "user" -> Role.USER
                "assistant" -> Role.ASSISTANT
                else -> continue
            }
            val text = row.nonEmptyString("text") ?: row.nonEmptyString("content") ?: continue
            add(Message(role, text))
        }
    }
    return HermesTranscriptPage(messages, result.historyCursor(), result.optBoolean("reset"))
}

private fun JSONObject.historyCursor(): String? =
    when (val cursor = opt("next_cursor")) {
        null, JSONObject.NULL -> null
        is String -> cursor.takeIf { it.isNotBlank() } ?: throw IOException("Empty Hermes history cursor")
        else -> throw IOException("Invalid Hermes history cursor")
    }

private fun sourceLabel(source: String?): String = when (source?.trim()?.lowercase(Locale.ROOT)) {
    "ada" -> "Ada"
    "cli" -> "CLI"
    "tui" -> "TUI"
    "gui", "desktop" -> "Desktop"
    "web", "webapp", "dashboard" -> "Web"
    "acp" -> "ACP"
    "api", "api_server" -> "API"
    "a2a" -> "A2A"
    "local" -> "Local"
    "cron" -> "Cron"
    "discord" -> "Discord"
    "email" -> "Email"
    "feishu" -> "Feishu"
    "line" -> "LINE"
    "matrix" -> "Matrix"
    "mattermost" -> "Mattermost"
    "signal" -> "Signal"
    "slack" -> "Slack"
    "sms" -> "SMS"
    "teams", "msteams" -> "Microsoft Teams"
    "telegram" -> "Telegram"
    "wechat", "weixin" -> "WeChat"
    "whatsapp", "whatsapp_cloud" -> "WhatsApp"
    "bluebubbles" -> "BlueBubbles"
    "homeassistant", "home_assistant" -> "Home Assistant"
    "dingtalk" -> "DingTalk"
    "webhook" -> "Webhook"
    "relay" -> "Relay"
    else -> "Unknown source"
}
