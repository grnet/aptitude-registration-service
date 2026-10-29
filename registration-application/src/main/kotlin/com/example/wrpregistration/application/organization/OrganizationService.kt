package com.example.wrpregistration.application.organization

import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID
@Transactional
class OrganizationService(
    private val organizationRepository: OrganizationRepository,
    private val representativeRepository: RepresentativeRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val generateId: () -> UUID = UUID::randomUUID,
) {
    fun create(command: OrganizationCommands): Organization {
        val representative = findRepresentative(command.representativeKeycloakId)
        ensureOrganizationDoesNotExist(command.orgId)

        val now = clock.instant()
        val organization = buildOrganization(command, now)

        val joinedRepresentative = representative.joinOrganization(
            orgInternalId = organization.internalId,
            joinedAt = now,
        )

        organizationRepository.save(organization)
        representativeRepository.save(joinedRepresentative)

        return organization
    }

    @Transactional(readOnly = true)
    fun getOrgDetailsForRepresentative(
        representativeKeycloakId: UUID,
    ): OrganizationDetails {
        val representative = findRepresentative(representativeKeycloakId)
        val organizationInternalId = organizationIdFromRepresentative(representative)

        val organization = findOrganization(organizationInternalId)

        val orgMembers = representativeRepository.findRepresentativesByOrganizationId(organizationInternalId)

        return OrganizationDetails(
            organization=organization,
            members=orgMembers,
        )

    }

    private fun findRepresentative(keycloakId: UUID): Representative =
        representativeRepository.findByKeycloakId(keycloakId)
            ?: throw RepresentativeNotFound(keycloakId)

    private fun findOrganization(
        internalId: UUID
    ): Organization =
        checkNotNull(organizationRepository.findByInternalId(internalId)) {
            "Representative references missing Organization $internalId"
        }
    private fun organizationIdFromRepresentative(
        representative: Representative,
    ): UUID =
        representative.orgInternalId ?: throw RepresentativeNotInOrganization(representative.keycloakID)


    private fun ensureOrganizationDoesNotExist(orgId: String) {
        if (organizationRepository.exists(orgId)) {
            throw OrganizationAlreadyInUse(orgId)
        }
    }

    private fun buildOrganization(
        command: OrganizationCommands,
        now: Instant,
    ): Organization =
        Organization(
            internalId = generateId(),
            organizationId = command.orgId,
            name = command.name,
            legalName = command.legalName,
            address = command.address,
            website = command.website,
            contactEmail = command.email,
            createdAt = now,
            updatedAt = now,
        )
}

class RepresentativeNotFound(
    val keycloakId: UUID,
) : RuntimeException(
    "Representative with Keycloak ID $keycloakId was not found",
)

class OrganizationAlreadyInUse(
    val orgId: String,
) : RuntimeException(
    "Organization ID $orgId is already in use",
)

class RepresentativeNotInOrganization(
    val representativeId: UUID,
): RuntimeException(
    "Representative $representativeId does not belong to any Organization"
)
