package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import dev.grnet.wrpregistration.domain.representatives.Representative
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
    /** Creates an Organization and atomically assigns the Representative to it. */
    fun create(command: OrganizationCommands): Organization {
        val representative = findRepresentative(command.representativeKeycloakId)
        ensureOrganizationDoesNotExist(command.orgId)

        val now = clock.instant()
        val organization = buildOrganization(command, now)

        val joinedRepresentative =
            representative.joinOrganization(
                orgInternalId = organization.internalId,
                joinedAt = now,
            )

        organizationRepository.save(organization)
        representativeRepository.save(joinedRepresentative)

        return organization
    }

    /** Applies an Organization update and returns its members with the new details. */
    fun update(command: UpdateOrganizationCommand): OrganizationDetails {
        val representative = findRepresentative(command.representativeKeycloakId)
        val orgInternalId = organizationIdFromRepresentative(representative)
        val organization = findOrganization(orgInternalId)

        val updatedOrg =
            organization.updateDetails(
                organizationId = resolveRequiredField(update = command.orgId, currentValue = organization.organizationId, fieldName = "id"),
                name = resolveRequiredField(update = command.name, currentValue = organization.name, fieldName = "name"),
                legalName = resolveOptionalField(update = command.legalName, currentValue = organization.legalName),
                address = resolveAddress(update = command.address, currentValue = organization.address),
                website = resolveOptionalField(update = command.website, currentValue = organization.website),
                contactEmail = resolveOptionalField(update = command.contactEmail, currentValue = organization.contactEmail),
                updatedAt = clock.instant(),
            )

        if (updatedOrg.organizationId != organization.organizationId) {
            ensureOrganizationDoesNotExist(updatedOrg.organizationId)
        }

        organizationRepository.save(updatedOrg)

        return loadOrganizationDetails(updatedOrg)
    }

    /** Returns the Organization and members visible to the Representative. */
    @Transactional(readOnly = true)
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

    private fun resolveRequiredField(
        update: FieldUpdate<String>,
        currentValue: String,
        fieldName: String,
    ): String =
        when (update) {
            FieldUpdate.Unchanged ->
                currentValue

            is FieldUpdate.Set ->
                update.value

            FieldUpdate.Clear ->
                throw InvalidOrganizationUpdate(
                    "$fieldName cannot be null",
                )
        }

    private fun <T> resolveOptionalField(
        update: FieldUpdate<T>,
        currentValue: T?,
    ): T? =
        when (update) {
            FieldUpdate.Unchanged ->
                currentValue

            is FieldUpdate.Set ->
                update.value

            FieldUpdate.Clear ->
                null
        }

    private fun resolveAddress(
        update: FieldUpdate<AddressUpdate>,
        currentValue: PostalAddress?,
    ): PostalAddress? =
        when (update) {
            FieldUpdate.Unchanged ->
                currentValue

            FieldUpdate.Clear ->
                null

            is FieldUpdate.Set ->
                PostalAddress(
                    street = resolveOptionalField(update = update.value.street, currentValue = currentValue?.street),
                    city = resolveOptionalField(update = update.value.city, currentValue = currentValue?.city),
                    postalCode = resolveOptionalField(update = update.value.postalCode, currentValue = currentValue?.postalCode),
                    country = resolveOptionalField(update = update.value.country, currentValue = currentValue?.country),
                )
        }

    private fun loadOrganizationDetails(organization: Organization): OrganizationDetails =
        OrganizationDetails(
            organization = organization,
            members = representativeRepository.findRepresentativesByOrganizationId(orgInternalId = organization.internalId),
        )
}

class OrganizationAlreadyInUse(
    val orgId: String,
) : RuntimeException(
        "Organization ID $orgId is already in use",
    )

class RepresentativeNotInOrganization(
    val representativeId: UUID,
) : RuntimeException(
        "Representative $representativeId does not belong to any Organization",
    )

class InvalidOrganizationUpdate(
    val reason: String,
) : RuntimeException(reason)
