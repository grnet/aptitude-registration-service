package com.example.wrpregistration.application.record

import com.example.wrpregistration.application.representative.RepresentativeRepository
import java.util.UUID
import org.springframework.transaction.annotation.Transactional

data class ListControlledRegistrationRecordsQuery(
    val representativeKeycloakId: UUID,
    val limit: Int = 50,
    val offset: Int = 0,
)

@Transactional
class ControlledRegistrationRecordService(
    private val recordQueryRepository:
    ControlledRegistrationRecordQueryRepository,
    private val representativeRepository: RepresentativeRepository,
) {

    @Transactional(readOnly = true)
    fun list(
        query: ListControlledRegistrationRecordsQuery,
    ): ControlledRegistrationRecordPage {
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