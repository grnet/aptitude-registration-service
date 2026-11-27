package dev.grnet.wrpregistration.application.profile

import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQuery
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.representative.OrganizationReadAccessPolicy
import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

data class RepresentativeProfile(
    val representative: Representative,
    val pendingEmail: String?,
    val organization: Organization?,
    val applications: List<RegistrationApplication>,
    val controlledRecords: List<ControlledRegistrationRecord>,
    val trustListEntries: List<TrustListEntry> = emptyList(),
)

@Transactional(readOnly = true)
class RepresentativeProfileService(
    private val representativeRepository: RepresentativeRepository,
    private val validationCodeRepository: ValidationCodeRepository,
    private val organizationRepository: OrganizationRepository,
    private val applicationQueryRepository: RegistrationApplicationQueryRepository,
    private val controlledRecordQueryRepository: ControlledRegistrationRecordQueryRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val organizationReadAccessPolicy: OrganizationReadAccessPolicy = OrganizationReadAccessPolicy(),
    private val trustListCatalog: TrustListCatalog = TrustListCatalog { emptyList() },
) {
    /** Builds the authenticated Representative's Organization-scoped dashboard. */
    fun getProfile(representativeKeycloakId: UUID): RepresentativeProfile {
        val representative = findRepresentative(representativeKeycloakId)
        if (representative.orgInternalId != null) {
            organizationReadAccessPolicy.requireAccess(representative)
        }

        val pendingEmail =
            validationCodeRepository
                .findPendingEmailChange(
                    representativeInternalId = representative.internalID,
                    queriedAt = clock.instant(),
                )?.email

        val organizationInternalId =
            representative.orgInternalId
                ?: return RepresentativeProfile(
                    representative = representative,
                    pendingEmail = pendingEmail,
                    organization = null,
                    applications = emptyList(),
                    controlledRecords = emptyList(),
                )

        val organization =
            checkNotNull(
                organizationRepository.findByInternalId(organizationInternalId),
            ) {
                "Representative references missing Organization"
            }

        return RepresentativeProfile(
            representative = representative,
            pendingEmail = pendingEmail,
            organization = organization,
            trustListEntries = trustListCatalog.findByOrganizationId(organization.organizationId),
            applications = findAllApplications(organizationInternalId),
            controlledRecords =
                findAllControlledRecords(
                    organizationInternalId,
                ),
        )
    }

    private fun findRepresentative(representativeKeycloakId: UUID): Representative =
        representativeRepository.findByKeycloakId(
            representativeKeycloakId,
        ) ?: throw RepresentativeNotFound(representativeKeycloakId)

    private fun findAllApplications(organizationInternalId: UUID): List<RegistrationApplication> {
        val applications = mutableListOf<RegistrationApplication>()
        var offset = 0

        do {
            val page =
                applicationQueryRepository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                        limit = PAGE_SIZE,
                        offset = offset,
                    ),
                )
            applications += page.items
            offset += page.items.size
        } while (
            applications.size.toLong() < page.total &&
            page.items.isNotEmpty()
        )

        return applications
    }

    private fun findAllControlledRecords(organizationInternalId: UUID): List<ControlledRegistrationRecord> {
        val records = mutableListOf<ControlledRegistrationRecord>()
        var offset = 0

        do {
            val page =
                controlledRecordQueryRepository.findAll(
                    ControlledRegistrationRecordQuery(
                        organizationInternalId = organizationInternalId,
                        limit = PAGE_SIZE,
                        offset = offset,
                    ),
                )
            records += page.items
            offset += page.items.size
        } while (
            records.size.toLong() < page.total &&
            page.items.isNotEmpty()
        )

        return records
    }

    private companion object {
        const val PAGE_SIZE = 200
    }
}
