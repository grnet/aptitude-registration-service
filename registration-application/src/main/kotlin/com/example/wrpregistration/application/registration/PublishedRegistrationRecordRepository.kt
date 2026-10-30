package com.example.wrpregistration.application.registration

import java.util.UUID

data class PublishedRegistrationRecord (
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
    fun findByWrpId(
        wrpId: String,
    ): PublishedRegistrationRecord?
}

