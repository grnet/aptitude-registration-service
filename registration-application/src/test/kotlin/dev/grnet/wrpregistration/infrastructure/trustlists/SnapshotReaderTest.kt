package dev.grnet.wrpregistration.infrastructure.trustlists

import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SnapshotReaderTest {
    private val reader = TrustListSnapshotReader(JsonMapper.builder().build())

    @Test
    fun readsAllLocalizedNamesOfEachEntity() {
        val payload =
            """
            {"LoTE":{"TrustedEntitiesList":[
              {"TrustedEntityInformation":{"TEName":[
                {"lang":"en","value":"Demo Wallet"},
                {"lang":"el","value":"Πορτοφόλι"}
              ]}}
            ]}}
            """.trimIndent()

        assertEquals(
            listOf(setOf("Demo Wallet", "Πορτοφόλι")),
            payload.byteInputStream().use(reader::readNames),
        )
    }

    @Test
    fun rejectsMissingEntityList() {
        assertFailsWith<IllegalArgumentException> {
            "{}".byteInputStream().use(reader::readNames)
        }
    }
}
