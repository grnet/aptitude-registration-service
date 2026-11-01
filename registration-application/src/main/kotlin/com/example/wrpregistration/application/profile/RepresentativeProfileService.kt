package com.example.wrpregistration.application.profile

import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.application.organization.OrganizationRepository
import com.example.wrpregistration.application.record.ControlledRegistrationRecord
import com.example.wrpregistration.application.record.ControlledRegistrationRecordQuery
import com.example.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationQuery
import com.example.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.application.representative.RepresentativeNotFound
import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.util.UUID
import org.springframework.transaction.annotation.Transactional

data class RepresentativeProfile(
    val representative: Representative,
    val pendingEmail: String?,
    val organization: Organization?,
    val applications: List<RegistrationApplication>,
    val controlledRecords: List<ControlledRegistrationRecord>,
)

@Transactional(readOnly = true)
class RepresentativeProfileService(
    private val representativeRepository: RepresentativeRepository,
    private val validationCodeRepository: ValidationCodeRepository,
    private val organizationRepository: OrganizationRepository,
    private val applicationQueryRepository:
        RegistrationApplicationQueryRepository,
    private val controlledRecordQueryRepository:
        ControlledRegistrationRecordQueryRepository,
    private val clock: Clock = Clock.systemUTC(),
) {

    fun getProfile(
        representativeKeycloakId: UUID,
    ): RepresentativeProfile {
        val representative = findRepresentative(representativeKeycloakId)
        val pendingEmail = validationCodeRepository
            .findPendingEmailChange(
                representativeInternalId = representative.internalID,
                queriedAt = clock.instant(),
            )
            ?.email

        val organizationInternalId = representative.orgInternalId
            ?: return RepresentativeProfile(
                representative = representative,
                pendingEmail = pendingEmail,
                organization = null,
                applications = emptyList(),
                controlledRecords = emptyList(),
            )

        val organization = checkNotNull(
            organizationRepository.findByInternalId(organizationInternalId),
        ) {
            "Representative references missing Organization"
        }

        return RepresentativeProfile(
            representative = representative,
            pendingEmail = pendingEmail,
            organization = organization,
            applications = findAllApplications(organizationInternalId),
            controlledRecords = findAllControlledRecords(
                organizationInternalId,
            ),
        )
    }

    private fun findRepresentative(
        representativeKeycloakId: UUID,
    ): Representative =
        representativeRepository.findByKeycloakId(
            representativeKeycloakId,
        ) ?: throw RepresentativeNotFound(representativeKeycloakId)

    private fun findAllApplications(
        organizationInternalId: UUID,
    ): List<RegistrationApplication> {
        val applications = mutableListOf<RegistrationApplication>()
        var offset = 0

        do {
            val page = applicationQueryRepository.findAll(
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

    private fun findAllControlledRecords(
        organizationInternalId: UUID,
    ): List<ControlledRegistrationRecord> {
        val records = mutableListOf<ControlledRegistrationRecord>()
        var offset = 0

        do {
            val page = controlledRecordQueryRepository.findAll(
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
