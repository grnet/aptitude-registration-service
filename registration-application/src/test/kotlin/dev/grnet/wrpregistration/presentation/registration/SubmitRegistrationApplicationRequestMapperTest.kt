package dev.grnet.wrpregistration.presentation.registration

import dev.grnet.wrpregistration.application.registration.RegistrationApplicationData
import dev.grnet.wrpregistration.application.registration.SubmitRegistrationApplicationCommand
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class SubmitRegistrationApplicationRequestMapperTest {
    private val jsonMapper = JsonMapper.builder().build()

    private val representativeKeycloakId =
        UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )

    @Test
    fun `maps create request and delegates canonicalization`() {
        val data =
            json(
                """
                {
                  "identifier": [
                    {"identifier": "wrp-acme"},
                    {"identifier": "wrp-secondary"},
                    {"identifier": "wrp-acme"}
                  ]
                }
                """.trimIndent(),
            )
        var canonicalizedNode: JsonNode? = null
        val canonicalizer =
            RegistrationApplicationJsonCanonicalizer {
                canonicalizedNode = it
                "{\"canonical\":true}"
            }

        val command =
            CreateRegistrationApplicationRequest(
                wrpId = "wrp-acme",
                data = data,
            ).toCommand(
                representativeKeycloakId = representativeKeycloakId,
                canonicalizer = canonicalizer,
            )

        assertEquals(
            SubmitRegistrationApplicationCommand.Create(
                representativeKeycloakId = representativeKeycloakId,
                wrpId = "wrp-acme",
                data =
                    RegistrationApplicationData(
                        canonicalJson = "{\"canonical\":true}",
                        identifiers =
                            setOf(
                                "wrp-acme",
                                "wrp-secondary",
                            ),
                    ),
            ),
            command,
        )
        assertSame(data, canonicalizedNode)
    }

    @Test
    fun `maps edit request`() {
        val command =
            EditRegistrationApplicationRequest(
                wrpId = "wrp-acme",
                data = validData(),
            ).toCommand(
                representativeKeycloakId,
                RegistrationApplicationJsonCanonicalizer { "{}" },
            )

        assertIs<SubmitRegistrationApplicationCommand.Edit>(command)
    }

    @Test
    fun `maps revoke request without canonicalization`() {
        var canonicalizedNode: JsonNode? = null

        val command =
            RevokeRegistrationApplicationRequest(
                wrpId = "wrp-acme",
            ).toCommand(
                representativeKeycloakId,
                RegistrationApplicationJsonCanonicalizer {
                    canonicalizedNode = it
                    "{}"
                },
            )

        assertEquals(
            SubmitRegistrationApplicationCommand.Revoke(
                representativeKeycloakId = representativeKeycloakId,
                wrpId = "wrp-acme",
            ),
            command,
        )
        assertNull(canonicalizedNode)
    }

    @Test
    fun `rejects blank WRP ID`() {
        assertFailsWith<InvalidRegistrationApplicationRequest> {
            CreateRegistrationApplicationRequest(
                wrpId = " ",
                data = validData(),
            ).toCommand(
                representativeKeycloakId,
                RegistrationApplicationJsonCanonicalizer { "{}" },
            )
        }
    }

    @Test
    fun `rejects revoke request containing data`() {
        assertFailsWith<InvalidRegistrationApplicationRequest> {
            RevokeRegistrationApplicationRequest(
                wrpId = "wrp-acme",
                data = json("{}"),
            ).toCommand(
                representativeKeycloakId,
                RegistrationApplicationJsonCanonicalizer { "{}" },
            )
        }
    }

    @Test
    fun `rejects data that is not an object`() {
        assertFailsWith<InvalidRegistrationApplicationRequest> {
            CreateRegistrationApplicationRequest(
                wrpId = "wrp-acme",
                data = json("[]"),
            ).toCommand(
                representativeKeycloakId,
                RegistrationApplicationJsonCanonicalizer { "[]" },
            )
        }
    }

    @Test
    fun `rejects missing empty or non-array identifier`() {
        listOf(
            "{}",
            "{\"identifier\": []}",
            "{\"identifier\": {}}",
        ).forEach { invalidData ->
            assertFailsWith<InvalidRegistrationApplicationRequest> {
                CreateRegistrationApplicationRequest(
                    wrpId = "wrp-acme",
                    data = json(invalidData),
                ).toCommand(
                    representativeKeycloakId,
                    RegistrationApplicationJsonCanonicalizer { "{}" },
                )
            }
        }
    }

    @Test
    fun `rejects malformed identifier entry`() {
        listOf(
            "{\"identifier\": [{}]}",
            "{\"identifier\": [{\"identifier\": \" \"}]}",
            "{\"identifier\": [{\"identifier\": 42}]}",
        ).forEach { invalidData ->
            assertFailsWith<InvalidRegistrationApplicationRequest> {
                EditRegistrationApplicationRequest(
                    wrpId = "wrp-acme",
                    data = json(invalidData),
                ).toCommand(
                    representativeKeycloakId,
                    RegistrationApplicationJsonCanonicalizer { "{}" },
                )
            }
        }
    }

    private fun validData(): JsonNode =
        json(
            """
            {
              "identifier": [
                {"identifier": "wrp-acme"}
              ]
            }
            """.trimIndent(),
        )

    private fun json(value: String): JsonNode = jsonMapper.readTree(value)
}
