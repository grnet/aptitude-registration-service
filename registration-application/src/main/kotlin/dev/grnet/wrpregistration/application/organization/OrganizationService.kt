package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/**
 * Reads the Organization of a User, and lets the User edit its details.
 * Organizations are not created through the API, and their ID and name
 * are not edited: they come from the Organization list.
 */
@Transactional(readOnly = true)
class OrganizationService(
    private val organizationRepository: OrganizationRepository,
    private val representativeRepository: RepresentativeRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    /** Returns the Organization and members visible to the Representative. */
    fun getOrgDetailsForRepresentative(representativeKeycloakId: UUID): OrganizationDetails {
        val representative = findRepresentative(representativeKeycloakId)
        val organizationInternalId = organizationIdFromRepresentative(representative)

        val organization = findOrganization(organizationInternalId)

        return loadOrganizationDetails(organization = organization)
    }

    /** Applies the edit to the Representative's own Organization and returns it. */
    @Transactional
    fun update(command: UpdateOrganizationCommand): OrganizationDetails {
        val representative = findRepresentative(command.representativeKeycloakId)
        val organization = findOrganization(organizationIdFromRepresentative(representative))

        val updated =
            organization.updateDetails(
                legalName = resolve(command.legalName, organization.legalName),
                address = resolveAddress(command.address, organization.address),
                website = resolve(command.website, organization.website),
                contactEmail = resolve(command.contactEmail, organization.contactEmail),
                updatedAt = clock.instant(),
            )
        organizationRepository.save(updated)

        return loadOrganizationDetails(updated)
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

    private fun <T> resolve(
        update: FieldUpdate<T>,
        current: T?,
    ): T? =
        when (update) {
            FieldUpdate.Unchanged -> current
            is FieldUpdate.Set -> update.value
            FieldUpdate.Clear -> null
        }

    /** Merges the address fields; an address with no field left is removed. */
    private fun resolveAddress(
        update: FieldUpdate<AddressUpdate>,
        current: PostalAddress?,
    ): PostalAddress? {
        val change =
            when (update) {
                FieldUpdate.Unchanged -> return current
                FieldUpdate.Clear -> return null
                is FieldUpdate.Set -> update.value
            }
        val street = resolve(change.street, current?.street)
        val city = resolve(change.city, current?.city)
        val postalCode = resolve(change.postalCode, current?.postalCode)
        val country = resolve(change.country, current?.country)
        if (street == null && city == null && postalCode == null && country == null) {
            return null
        }
        return try {
            PostalAddress(street = street, city = city, postalCode = postalCode, country = country)
        } catch (exception: IllegalArgumentException) {
            throw InvalidOrganizationUpdate(exception.message ?: "Invalid address")
        }
    }
}

class RepresentativeNotInOrganization(
    val representativeId: UUID,
) : RuntimeException(
        "Representative $representativeId does not belong to any Organization",
    )
