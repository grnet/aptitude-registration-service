package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.AddressUpdate
import dev.grnet.wrpregistration.application.organization.FieldUpdate
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.util.UUID
import kotlin.test.assertEquals

class UpdateOrganizationRequestTest {
    private val jsonMapper = JsonMapper.builder().build()

    private val representativeKeycloakId =
        UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )

    @Test
    fun `maps supplied null and absent string fields`() {
        val patch =
            jsonObject(
                """
                {
                  "name": "Updated organization",
                  "website": null
                }
                """.trimIndent(),
            )

        val command =
            patch.toUpdateOrganizationCommand(
                representativeKeycloakId,
            )

        assertEquals(
            representativeKeycloakId,
            command.representativeKeycloakId,
        )
        assertEquals(FieldUpdate.Unchanged, command.orgId)
        assertEquals(
            FieldUpdate.Set("Updated organization"),
            command.name,
        )
        assertEquals(FieldUpdate.Unchanged, command.legalName)
        assertEquals(FieldUpdate.Unchanged, command.address)
        assertEquals(FieldUpdate.Clear, command.website)
        assertEquals(FieldUpdate.Unchanged, command.contactEmail)
    }

    @Test
    fun `maps individual address fields`() {
        val patch =
            jsonObject(
                """
                {
                  "address": {
                    "street": null,
                    "city": "Thessaloniki"
                  }
                }
                """.trimIndent(),
            )

        val command =
            patch.toUpdateOrganizationCommand(
                representativeKeycloakId,
            )

        assertEquals(
            FieldUpdate.Set(
                AddressUpdate(
                    street = FieldUpdate.Clear,
                    city = FieldUpdate.Set("Thessaloniki"),
                    postalCode = FieldUpdate.Unchanged,
                    country = FieldUpdate.Unchanged,
                ),
            ),
            command.address,
        )
    }

    @Test
    fun `maps null address to clear`() {
        val patch =
            jsonObject(
                """
                {
                  "address": null
                }
                """.trimIndent(),
            )

        val command =
            patch.toUpdateOrganizationCommand(
                representativeKeycloakId,
            )

        assertEquals(FieldUpdate.Clear, command.address)
    }

    @Test
    fun `rejects non string field value`() {
        val patch =
            jsonObject(
                """
                {
                  "name": 42
                }
                """.trimIndent(),
            )

        val exception =
            assertThrows<InvalidOrganizationPatch> {
                patch.toUpdateOrganizationCommand(
                    representativeKeycloakId,
                )
            }

        assertEquals(
            "Field 'name' must be a string or null",
            exception.reason,
        )
    }

    @Test
    fun `rejects non object address`() {
        val patch =
            jsonObject(
                """
                {
                  "address": "Athens"
                }
                """.trimIndent(),
            )

        val exception =
            assertThrows<InvalidOrganizationPatch> {
                patch.toUpdateOrganizationCommand(
                    representativeKeycloakId,
                )
            }

        assertEquals(
            "Field 'address' must be an AddressUpdate object or null",
            exception.reason,
        )
    }

    @Test
    fun `rejects empty patch`() {
        val patch = jsonObject("{}")

        val exception =
            assertThrows<InvalidOrganizationPatch> {
                patch.toUpdateOrganizationCommand(
                    representativeKeycloakId,
                )
            }

        assertEquals(
            "Patch must contain at least one field",
            exception.reason,
        )
    }

    @Test
    fun `rejects empty organization ID`() {
        val patch =
            jsonObject(
                """
                {
                  "id": ""
                }
                """.trimIndent(),
            )

        val exception =
            assertThrows<InvalidOrganizationPatch> {
                patch.toUpdateOrganizationCommand(
                    representativeKeycloakId,
                )
            }

        assertEquals(
            "Field 'id' must not be empty",
            exception.reason,
        )
    }

    @Test
    fun `rejects empty organization name`() {
        val patch =
            jsonObject(
                """
                {
                  "name": ""
                }
                """.trimIndent(),
            )

        val exception =
            assertThrows<InvalidOrganizationPatch> {
                patch.toUpdateOrganizationCommand(
                    representativeKeycloakId,
                )
            }

        assertEquals(
            "Field 'name' must not be empty",
            exception.reason,
        )
    }

    private fun jsonObject(json: String): ObjectNode = jsonMapper.readTree(json) as ObjectNode
}
