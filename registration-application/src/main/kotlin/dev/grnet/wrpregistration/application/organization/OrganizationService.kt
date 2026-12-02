package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Reads the Organization of a User. Organizations are not created or edited
 * through the API: they come from the Organization list.
 */
@Transactional(readOnly = true)
class OrganizationService(
    private val organizationRepository: OrganizationRepository,
    private val representativeRepository: RepresentativeRepository,
) {
    /** Returns the Organization and members visible to the Representative. */
    fun getOrgDetailsForRepresentative(representativeKeycloakId: UUID): OrganizationDetails {
        val representative = findRepresentative(representativeKeycloakId)
        val organizationInternalId = organizationIdFromRepresentative(representative)

        val organization = findOrganization(organizationInternalId)

        return loadOrganizationDetails(organization = organization)
    }

    private fun findRepresentative(keycloakId: UUID): Representative =
        representativeRepository.findByKeycloakId(keycloakId)
            ?: throw RepresentativeNotFound(keycloakId)

    private fun findOrganization(internalId: UUID): Organization =
        checkNotNull(organizationRepository.findByInternalId(internalId)) {
            "Representative references missing Organization $internalId"
        }

    private fun organizationIdFromRepresentative(representative: Representative): UUID =
        representative.orgInternalId ?: throw RepresentativeNotInOrganization(representative.keycloakID)

    private fun loadOrganizationDetails(organization: Organization): OrganizationDetails =
        OrganizationDetails(
            organization = organization,
            emailDomains = organizationRepository.findEmailDomains(organization.internalId),
            members = representativeRepository.findRepresentativesByOrganizationId(orgInternalId = organization.internalId),
        )
}

class RepresentativeNotInOrganization(
    val representativeId: UUID,
) : RuntimeException(
        "Representative $representativeId does not belong to any Organization",
    )
