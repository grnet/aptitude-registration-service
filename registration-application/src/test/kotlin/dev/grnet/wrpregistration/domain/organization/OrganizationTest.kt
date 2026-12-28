package dev.grnet.wrpregistration.domain.organization

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OrganizationTest {
    @Test
    fun `organization can be created with valid data`() {
        val internalId =
            UUID.fromString("78509626-2b05-4a18-aac7-82187564b651")

        val timestamp =
            Instant.parse("2026-10-18T10:00:00Z")

        val address =
            PostalAddress(
                street = "Example Street 10",
                city = "Athens",
                postalCode = "10558",
                country = "EL",
            )

        val organization =
            Organization(
                internalId = internalId,
                organizationId = "org-acme",
                name = "ACME ELLAS",
                legalName = "ACME ELLAS S.A.",
                address = address,
                website = "https://example.com",
                contactEmail = "contact@example.com",
                createdAt = timestamp,
                updatedAt = timestamp,
            )

        assertEquals("org-acme", organization.organizationId)
        assertEquals("ACME ELLAS", organization.name)
        assertEquals(address, organization.address)
        assertEquals("EL", organization.address?.country)
    }

    @Test
    fun `organization ID cannot be empty`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                createOrganization(
                    organizationId = "",
                    name = "ACME ELLAS",
                )
            }

        assertEquals(
            "Organization id must not be empty",
            exception.message,
        )
    }

    @Test
    fun `organization name cannot be empty`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                createOrganization(
                    organizationId = "org-acme",
                    name = "",
                )
            }

        assertEquals(
            "Name must not be empty",
            exception.message,
        )
    }

    @Test
    fun `country code must contain two uppercase letters`() {
        assertEquals("EL", PostalAddress(country = "EL").country)

        assertFailsWith<IllegalArgumentException> {
            PostalAddress(country = "el")
        }

        assertFailsWith<IllegalArgumentException> {
            PostalAddress(country = "GRC")
        }

        assertFailsWith<IllegalArgumentException> {
            PostalAddress(country = "G")
        }
    }

    @Test
    fun `country is optional`() {
        val address =
            PostalAddress(
                city = "Athens",
            )

        assertEquals(null, address.country)
    }

    @Test
    fun `listed organization may have no email domains`() {
        val listing =
            OrganizationListing(
                id = UUID.fromString("78509626-2b05-4a18-aac7-82187564b651"),
                organizationId = "org-acme",
                name = "ACME ELLAS",
                listed = true,
                emailDomains = emptySet(),
            )

        assertEquals(emptySet(), listing.emailDomains)
    }

    private fun createOrganization(
        organizationId: String,
        name: String,
    ): Organization {
        val timestamp =
            Instant.parse("2026-10-18T10:00:00Z")

        return Organization(
            internalId =
                UUID.fromString(
                    "78509626-2b05-4a18-aac7-82187564b651",
                ),
            organizationId = organizationId,
            name = name,
            createdAt = timestamp,
            updatedAt = timestamp,
        )
    }
}
