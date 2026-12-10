package dev.ada.mobile

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class HermesModelsTest {
    @Test
    fun preservesProviderIdentityAndAvailabilityForSharedModelIds() {
        val catalog = parseHermesModels(JSONObject("""
            {"provider":"second","model":"shared","providers":[
                {"slug":"first","name":"First","authenticated":true,"models":["shared","open"],
                 "limit":{"scope":"models","models":{"shared":"later"}}},
                {"slug":"second","name":"Second","authenticated":true,"models":["shared"],
                 "limit":{"scope":"account"}},
                {"slug":"third","name":"Third","models":["unknown"]}
            ]}
        """.trimIndent()))

        assertEquals(HermesModelId("second", "shared"), catalog.defaultModel)
        assertEquals(
            mapOf(
                HermesModelId("first", "shared") to HermesModelAvailability.LIMITED,
                HermesModelId("first", "open") to HermesModelAvailability.LISTED,
                HermesModelId("second", "shared") to HermesModelAvailability.LIMITED,
                HermesModelId("third", "unknown") to HermesModelAvailability.UNKNOWN,
            ),
            catalog.models.associate { it.id to it.availability },
        )
    }
}
