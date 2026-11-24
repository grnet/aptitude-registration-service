package dev.grnet.wrpregistration.presentation.registration

import org.junit.jupiter.api.Test
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class SubmitRegistrationApplicationRequestTest {
    private val jsonMapper =
        JsonMapper
            .builder()
            .addModule(KotlinModule.Builder().build())
            .build()

    @Test
    fun `deserializes create application request`() {
        val request =
            readRequest(
                """
                {
                  "intent": "create",
                  "wrpId": "wrp-acme",
                  "data": {
                    "identifier": [
                      {"identifier": "wrp-acme"}
                    ]
                  }
                }
                """.trimIndent(),
            )

        val create =
            assertIs<CreateRegistrationApplicationRequest>(
                request,
            )
        assertEquals("wrp-acme", create.wrpId)
        assertEquals(
            "wrp-acme",
            create.data["identifier"][0]["identifier"].asString(),
        )
    }

    @Test
    fun `deserializes edit application request`() {
        val request =
            readRequest(
                """
                {
                  "intent": "edit",
                  "wrpId": "wrp-acme",
                  "data": {"identifier": []}
                }
                """.trimIndent(),
            )

        assertIs<EditRegistrationApplicationRequest>(request)
    }

    @Test
    fun `deserializes revoke application request without data`() {
        val request =
            readRequest(
                """
                {
                  "intent": "revoke",
                  "wrpId": "wrp-acme"
                }
                """.trimIndent(),
            )

        val revoke =
            assertIs<RevokeRegistrationApplicationRequest>(
                request,
            )
        assertEquals("wrp-acme", revoke.wrpId)
        assertEquals(null, revoke.data)
    }

    @Test
    fun `rejects unsupported application intent`() {
        assertFailsWith<JacksonException> {
            readRequest(
                """
                {
                  "intent": "unknown",
                  "wrpId": "wrp-acme"
                }
                """.trimIndent(),
            )
        }
    }

    @Test
    fun `rejects create application without data`() {
        assertFailsWith<JacksonException> {
            readRequest(
                """
                {
                  "intent": "create",
                  "wrpId": "wrp-acme"
                }
                """.trimIndent(),
            )
        }
    }

    @Test
    fun `retains revoke data for mapper validation`() {
        val request =
            readRequest(
                """
                {
                  "intent": "revoke",
                  "wrpId": "wrp-acme",
                  "data": {}
                }
                """.trimIndent(),
            )

        val revoke =
            assertIs<RevokeRegistrationApplicationRequest>(
                request,
            )
        assertNotNull(revoke.data)
    }

    private fun readRequest(json: String): SubmitRegistrationApplicationRequest =
        jsonMapper.readValue(
            json,
            SubmitRegistrationApplicationRequest::class.java,
        )
}
