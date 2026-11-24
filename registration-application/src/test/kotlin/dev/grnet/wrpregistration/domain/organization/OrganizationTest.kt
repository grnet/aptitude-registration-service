package dev.grnet.wrpregistration.domain.organization

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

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
    fun `organization details can be updated`() {
        val createdAt =
            Instant.parse(
                "2026-10-18T10:00:00Z",
            )
        val updatedAt =
            Instant.parse(
                "2026-10-29T18:00:00Z",
            )
        val organization =
            Organization(
                internalId =
                    UUID.fromString(
                        "78509626-2b05-4a18-aac7-82187564b651",
                    ),
                organizationId = "org-acme",
                name = "ACME ELLAS",
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        val newAddress =
            PostalAddress(
                street = "New Street 20",
                city = "Athens",
                postalCode = "10558",
                country = "GR",
            )

        val result =
            organization.updateDetails(
                organizationId = "org-acme-updated",
                name = "ACME Greece",
                legalName = "ACME Greece S.A.",
                address = newAddress,
                website = "https://new.example.com",
                contactEmail = "new@example.com",
                updatedAt = updatedAt,
            )

        assertEquals(organization.internalId, result.internalId)
        assertEquals(createdAt, result.createdAt)
        assertEquals(updatedAt, result.updatedAt)
        assertEquals(
            "org-acme-updated",
            result.organizationId,
        )
        assertEquals("ACME Greece", result.name)
        assertEquals("ACME Greece S.A.", result.legalName)
        assertEquals(newAddress, result.address)
        assertEquals(
            "https://new.example.com",
            result.website,
        )
        assertEquals(
            "new@example.com",
            result.contactEmail,
        )
    }

    @Test
    fun `optional organization details can be cleared`() {
        val createdAt =
            Instant.parse(
                "2026-10-18T10:00:00Z",
            )
        val updatedAt =
            Instant.parse(
                "2026-10-29T18:00:00Z",
            )
        val organization =
            Organization(
                internalId =
                    UUID.fromString(
                        "78509626-2b05-4a18-aac7-82187564b651",
                    ),
                organizationId = "org-acme",
                name = "ACME Greece",
                legalName = "ACME Greece S.A.",
                address = PostalAddress(country = "GR"),
                website = "https://example.com",
                contactEmail = "contact@example.com",
                createdAt = createdAt,
                updatedAt = createdAt,
            )

        val result =
            organization.updateDetails(
                organizationId = organization.organizationId,
                name = organization.name,
                legalName = null,
                address = null,
                website = null,
                contactEmail = null,
                updatedAt = updatedAt,
            )

        assertNull(result.legalName)
        assertNull(result.address)
        assertNull(result.website)
        assertNull(result.contactEmail)
        assertEquals(updatedAt, result.updatedAt)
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
