package dev.grnet.wrpregistration.application.registration

import java.util.UUID

data class PublishedRegistrationRecord(
    val id: UUID,
    val wrpId: String,
    val organizationInternalId: UUID,
) {
    init {
        require(wrpId.isNotBlank()) {
            "Published registration record WRP ID must not be blank"
        }
    }
}

interface PublishedRegistrationRecordRepository {
    /** Finds the currently published record for a WRP identifier. */
    fun findByWrpId(wrpId: String): PublishedRegistrationRecord?
}
