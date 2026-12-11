package dev.ada.mobile

import org.json.JSONObject

internal data class HermesModelId(val provider: String, val model: String) {
    val display: String get() = "$model ($provider)"

    fun toJson(): JSONObject = JSONObject().put("provider", provider).put("model", model)
}

internal fun JSONObject.modelId(): HermesModelId? {
    val provider = nonEmptyString("provider") ?: return null
    val model = nonEmptyString("model") ?: return null
    return HermesModelId(provider, model)
}

internal enum class HermesModelAvailability(val label: String) {
    LISTED("Listed · live status untested"),
    UNKNOWN("Authentication status unknown"),
    AUTH_REQUIRED("Provider sign-in required"),
    UNAVAILABLE("Unavailable on this account"),
    LIMITED("Rate or usage limit reached"),
}

internal data class HermesModel(
    val id: HermesModelId,
    val providerName: String,
    val availability: HermesModelAvailability,
) {
    val selectable: Boolean get() = availability != HermesModelAvailability.AUTH_REQUIRED &&
        availability != HermesModelAvailability.UNAVAILABLE
}

internal data class HermesModels(
    val models: List<HermesModel>,
    val defaultModel: HermesModelId?,
    val currentModel: HermesModelId?,
)

internal fun parseHermesModels(result: JSONObject): HermesModels {
    val providers = result.getJSONArray("providers")
    val default = result.modelId()
    val rows = buildList {
        for (index in 0 until providers.length()) {
            val row = providers.optJSONObject(index) ?: continue
            val provider = row.nonEmptyString("slug") ?: continue
            val models = row.optJSONArray("models")
            val unavailable = row.optJSONArray("unavailable_models")
            val limit = row.optJSONObject("limit")
            for (modelIndex in 0 until (models?.length() ?: 0)) {
                val model = (models?.opt(modelIndex) as? String)?.takeIf { it.isNotBlank() } ?: continue
                val availability = when {
                    row.opt("authenticated") == false -> HermesModelAvailability.AUTH_REQUIRED
                    unavailable != null && (0 until unavailable.length()).any { unavailable.opt(it) == model } ->
                        HermesModelAvailability.UNAVAILABLE
                    limit?.optString("scope") == "account" || limit?.optJSONObject("models")?.has(model) == true ->
                        HermesModelAvailability.LIMITED
                    row.opt("authenticated") == true -> HermesModelAvailability.LISTED
                    else -> HermesModelAvailability.UNKNOWN
                }
                add(HermesModel(HermesModelId(provider, model), row.nonEmptyString("name") ?: provider, availability))
            }
        }
        if (default != null && none { it.id == default }) {
            add(HermesModel(default, default.provider, HermesModelAvailability.UNKNOWN))
        }
    }.distinctBy { it.id }
    return HermesModels(rows, default, null)
}

internal enum class HermesModelFailure(val reason: String, val chatMessage: String) {
    RATE_LIMIT("reported a rate or usage limit", "The model provider hit its rate or usage limit. Try again later."),
    BILLING("reported a billing or quota issue", "The model provider reported a billing issue. Your message did not receive a reply."),
    UNAVAILABLE("is unavailable", "The server reported that the model or provider is unavailable."),
    AUTH("requires provider authentication", "The server could not authenticate with the model provider.");

    companion object {
        fun from(payload: JSONObject): HermesModelFailure? {
            val surface = payload.optJSONObject("error_surface")
            val code = surface?.nonEmptyString("code") ?: payload.nonEmptyString("failure_reason")
            return when (code) {
                "rate_limit", "upstream_rate_limit", "free_tier_rate_limited" -> RATE_LIMIT
                "billing", "billing_unverified", "usage_window" -> BILLING
                "auth", "auth_permanent", "launch_credentials_unavailable" -> AUTH
                "model_not_found", "model_unavailable", "provider_unavailable", "local_runtime_unavailable",
                "model_entitlement", "overloaded", "server_error", "free_tier_at_capacity", "free_tier_outage" -> UNAVAILABLE
                else -> null
            }
        }
    }
}

internal data class HermesModelTest(val message: String, val verified: Boolean = false)

internal sealed interface HermesModelSwitch {
    data object Applied : HermesModelSwitch
    data object Unconfirmed : HermesModelSwitch
    data class Confirmation(val token: String) : HermesModelSwitch
}
