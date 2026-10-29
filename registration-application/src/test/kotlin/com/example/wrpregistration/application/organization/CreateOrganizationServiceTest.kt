package com.example.wrpregistration.application.organization

import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.representatives.Representative
import com.example.wrpregistration.domain.representatives.RepresentativeAlreadyToOrganization
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import org.junit.jupiter.api.Test

class OrganizationServiceTest {

    private val now = Instant.parse("2026-10-18T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val organizationInternalId =
        UUID.fromString("7d145310-2b17-4bc6-a0ec-6b1ed7c09125")

    @Test
    fun `creates organization and joins representative`() {
        val representative = createRepresentative()
        val organizationRepository = FakeOrganizationRepository()
        val representativeRepository = FakeRepresentativeRepository(representative)
        val service = createService(organizationRepository, representativeRepository)

        val result = service.create(
            OrganizationCommands(
                representativeKeycloakId = representative.keycloakID,
                orgId = "org-acme",
                name = "ACME Greece",
            ),
        )

        assertEquals(organizationInternalId, result.internalId)
        assertEquals("org-acme", result.organizationId)
        assertEquals(now, result.createdAt)
        assertSame(result, organizationRepository.savedOrganization)
        assertEquals(
            organizationInternalId,
            representativeRepository.savedRepresentative?.orgInternalId,
        )
        assertEquals(now, representativeRepository.savedRepresentative?.joinedAt)
    }

    @Test
    fun `rejects organization ID that is already in use`() {
        val representative = createRepresentative()
        val organizationRepository = FakeOrganizationRepository(exists = true)
        val representativeRepository = FakeRepresentativeRepository(representative)
        val service = createService(organizationRepository, representativeRepository)

        assertFailsWith<OrganizationAlreadyInUse> {
            service.create(
                OrganizationCommands(
                    representativeKeycloakId = representative.keycloakID,
                    orgId = "org-acme",
                    name = "ACME Greece",
                ),
            )
        }

        assertNull(organizationRepository.savedOrganization)
        assertNull(representativeRepository.savedRepresentative)
    }

    @Test
    fun `rejects representative who already belongs to organization`() {
        val representative = createRepresentative().joinOrganization(
            orgInternalId = UUID.randomUUID(),
            joinedAt = now,
        )
        val organizationRepository = FakeOrganizationRepository()
        val representativeRepository = FakeRepresentativeRepository(representative)
        val service = createService(organizationRepository, representativeRepository)

        assertFailsWith<RepresentativeAlreadyToOrganization> {
            service.create(
                OrganizationCommands(
                    representativeKeycloakId = representative.keycloakID,
                    orgId = "org-acme",
                    name = "ACME Greece",
                ),
            )
        }

        assertNull(organizationRepository.savedOrganization)
        assertNull(representativeRepository.savedRepresentative)
    }

    @Test
    fun `rejects unknown representative`() {
        val organizationRepository = FakeOrganizationRepository()
        val representativeRepository = FakeRepresentativeRepository(null)
        val service = createService(organizationRepository, representativeRepository)

        assertFailsWith<RepresentativeNotFound> {
            service.create(
                OrganizationCommands(
                    representativeKeycloakId = UUID.randomUUID(),
                    orgId = "org-acme",
                    name = "ACME Greece",
                ),
            )
        }

        assertNull(organizationRepository.savedOrganization)
        assertNull(representativeRepository.savedRepresentative)
    }

    @Test
    fun `gets organization and members for representative`() {
        val organization = existingOrganization()
        val representative = createRepresentative()
            .joinOrganization(
                orgInternalId = organization.internalId,
                joinedAt = now,
            )
        val organizationRepository = FakeOrganizationRepository(
            organization = organization,
        )
        val representativeRepository =
            FakeRepresentativeRepository(representative)
        val service = createService(
            organizationRepository,
            representativeRepository,
        )

        val result = service.getOrgDetailsForRepresentative(
            representative.keycloakID,
        )

        assertSame(organization, result.organization)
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
        val service = createService(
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
            clock = clock,
            generateId = { organizationInternalId },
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

    private fun existingOrganization(): Organization =
        Organization(
            internalId = organizationInternalId,
            organizationId = "org-acme",
            name = "ACME Greece",
            createdAt = now,
            updatedAt = now,
        )
}

private class FakeOrganizationRepository(
    private val exists: Boolean = false,
    private val organization: Organization? = null
) : OrganizationRepository {

    var savedOrganization: Organization? = null
        private set

    override fun exists(orgId: String): Boolean = exists

    override fun findByInternalId(internalId: UUID): Organization? =
        organization?.takeIf {
            it.internalId == internalId
        } ?: savedOrganization?.takeIf {
            it.internalId == internalId
        }

    override fun save(organization: Organization) {
        savedOrganization = organization
    }
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {

    var savedRepresentative: Representative? = null
        private set

    override fun findByKeycloakId(keycloakId: UUID): Representative? =
        representative?.takeIf { it.keycloakID == keycloakId }

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> =
        listOfNotNull(representative).filter { it.orgInternalId == orgInternalId }

    override fun save(representative: Representative) {
        savedRepresentative = representative
    }
}
