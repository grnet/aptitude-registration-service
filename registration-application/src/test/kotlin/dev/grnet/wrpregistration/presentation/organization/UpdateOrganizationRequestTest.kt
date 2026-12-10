package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.AddressUpdate
import dev.grnet.wrpregistration.application.organization.FieldUpdate
import dev.grnet.wrpregistration.application.organization.InvalidOrganizationUpdate
import dev.grnet.wrpregistration.application.organization.UpdateOrganizationCommand
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UpdateOrganizationRequestTest {
    private val mapper = JsonMapper.builder().build()
    private val keycloakId = UUID.fromString("08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52")

    private fun parse(json: String): UpdateOrganizationCommand =
        (mapper.readTree(json) as ObjectNode).toUpdateOrganizationCommand(keycloakId)

    private fun reason(json: String): String = assertFailsWith<InvalidOrganizationUpdate> { parse(json) }.reason

    @Test
    fun `a field left out is unchanged, a value sets it and null removes it`() {
        assertEquals(
            UpdateOrganizationCommand(
                representativeKeycloakId = keycloakId,
                legalName = FieldUpdate.Set("GRNET S.A."),
                website = FieldUpdate.Clear,
            ),
            parse("""{"legalName": "  GRNET S.A. ", "website": null}"""),
        )
    }

    @Test
    fun `the address is merged field by field`() {
        assertEquals(
            FieldUpdate.Set(AddressUpdate(city = FieldUpdate.Set("Athens"), postalCode = FieldUpdate.Clear)),
            parse("""{"address": {"city": "Athens", "postalCode": null}}""").address,
        )
        assertEquals(FieldUpdate.Clear, parse("""{"address": null}""").address)
    }

    @Test
    fun `fields of the Organization list cannot be edited`() {
        listOf("id", "name", "emailDomains", "members").forEach { field ->
            assertEquals(
                "Field '$field' cannot be edited: it comes from the list of APTITUDE Organizations",
                reason("""{"$field": "x"}"""),
            )
        }
    }

    @Test
    fun `invalid patches are refused`() {
        assertEquals("The patch must contain at least one field", reason("{}"))
        assertEquals("Unknown field 'phone'", reason("""{"phone": "+30 210 0000000"}"""))
        assertEquals("Unknown field 'address.region'", reason("""{"address": {"region": "Attica"}}"""))
        assertEquals("Field 'website' must be a string or null", reason("""{"website": 42}"""))
        assertEquals("Field 'address' must be an object or null", reason("""{"address": "Athens"}"""))
        assertEquals(
            "Field 'address.city' must not be blank; use null to remove it",
            reason("""{"address": {"city": " "}}"""),
        )
    }
}
