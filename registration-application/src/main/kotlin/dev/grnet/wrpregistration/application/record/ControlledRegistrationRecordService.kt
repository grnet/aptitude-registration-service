package dev.grnet.wrpregistration.application.record

import dev.grnet.wrpregistration.application.representative.OrganizationReadAccessPolicy
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

data class ListControlledRegistrationRecordsQuery(
    val representativeKeycloakId: UUID,
    val limit: Int = 50,
    val offset: Int = 0,
)

@Transactional
class ControlledRegistrationRecordService(
    private val recordQueryRepository: ControlledRegistrationRecordQueryRepository,
    private val representativeRepository: RepresentativeRepository,
    private val readAccessPolicy: OrganizationReadAccessPolicy = OrganizationReadAccessPolicy(),
) {
    /** Lists published records visible to the authenticated Organization. */
    @Transactional(readOnly = true)
    fun list(query: ListControlledRegistrationRecordsQuery): ControlledRegistrationRecordPage {
        val representative =
            representativeRepository.findByKeycloakId(
                query.representativeKeycloakId,
            )
                ?: throw ControlledRegistrationRecordAccessDenied(
                    query.representativeKeycloakId,
                )

        val organizationInternalId =
            representative.orgInternalId
                ?: throw ControlledRegistrationRecordAccessDenied(
                    query.representativeKeycloakId,
                )

        readAccessPolicy.requireAccess(representative)

        return recordQueryRepository.findAll(
            ControlledRegistrationRecordQuery(
                organizationInternalId = organizationInternalId,
                limit = query.limit,
                offset = query.offset,
            ),
        )
    }
}

class ControlledRegistrationRecordAccessDenied(
    val representativeKeycloakId: UUID,
) : RuntimeException(
        "Representative cannot access controlled registration records",
    )
