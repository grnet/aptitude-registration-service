package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class OrganizationServiceTest {
    private val now = Instant.parse("2026-10-18T12:00:00Z")
    private val organizationInternalId =
        UUID.fromString("7d145310-2b17-4bc6-a0ec-6b1ed7c09125")

    @Test
    fun `gets organization and members for representative`() {
        val organization = existingOrganization()
        val representative =
            createRepresentative()
                .joinOrganization(
                    orgInternalId = organization.internalId,
                    joinedAt = now,
                )
        val organizationRepository =
            FakeOrganizationRepository(
                organization = organization,
            )
        val representativeRepository =
            FakeRepresentativeRepository(representative)
        val service =
            createService(
                organizationRepository,
                representativeRepository,
            )

        val result =
            service.getOrgDetailsForRepresentative(
                representative.keycloakID,
            )

        assertSame(organization, result.organization)
        assertEquals(listOf("acme.example"), result.emailDomains)
        assertEquals(
            listOf(representative),
            result.members,
        )
    }

    @Test
    fun `rejects organization lookup when representative has no organization`() {
        val representative = createRepresentative()
        val organizationRepository = FakeOrganizationRepository()
        val representativeRepository =
            FakeRepresentativeRepository(representative)
        val service =
            createService(
                organizationRepository,
                representativeRepository,
            )

        assertFailsWith<RepresentativeNotInOrganization> {
            service.getOrgDetailsForRepresentative(
                representative.keycloakID,
            )
        }
    }

    private fun createService(
        organizationRepository: OrganizationRepository,
        representativeRepository: RepresentativeRepository,
    ): OrganizationService =
        OrganizationService(
            organizationRepository = organizationRepository,
            representativeRepository = representativeRepository,
        )

    private fun createRepresentative(): Representative {
        val createdAt = Instant.parse("2026-10-18T10:00:00Z")

        return Representative(
            internalID = UUID.fromString("461d58bc-830d-45ad-b81d-e060fb545135"),
            keycloakID = UUID.fromString("08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52"),
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = createdAt,
            updatedAt = createdAt,
            syncedAt = createdAt,
        )
    }

    private fun existingOrganization(): Organization {
        val createdAt =
            Instant.parse(
                "2026-10-18T10:00:00Z",
            )

        return Organization(
            internalId = organizationInternalId,
            organizationId = "org-acme",
            name = "ACME Greece",
            legalName = "ACME Greece S.A.",
            address =
                PostalAddress(
                    street = "Old Street 10",
                    city = "Athens",
                    postalCode = "10558",
                    country = "GR",
                ),
            website = "https://example.com",
            contactEmail = "contact@example.com",
            createdAt = createdAt,
            updatedAt = createdAt,
        )
    }
}

private class FakeOrganizationRepository(
    private val organization: Organization? = null,
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean = error("Not used")

    override fun findByInternalId(internalId: UUID): Organization? =
        organization?.takeIf {
            it.internalId == internalId
        }

    override fun findEmailDomains(internalId: UUID): List<String> = listOf("acme.example")

    override fun save(organization: Organization): Unit = error("Not used")
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {
    override fun existsByEmail(email: String): Boolean = error("Not used")

    override fun findByEmail(email: String): Representative? = error("Not used")

    override fun findByKeycloakId(keycloakId: UUID): Representative? = representative?.takeIf { it.keycloakID == keycloakId }

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> =
        listOfNotNull(representative).filter { it.orgInternalId == orgInternalId }

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? = representative?.takeIf { it.internalID == internalId }

    override fun save(representative: Representative): Unit = error("Not used")
}
