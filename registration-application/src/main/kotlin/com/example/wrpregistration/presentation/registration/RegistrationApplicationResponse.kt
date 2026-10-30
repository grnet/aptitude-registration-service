package com.example.wrpregistration.presentation.registration

import com.example.wrpregistration.domain.registration.RegistrationApplication
import java.time.Instant
import java.util.UUID


data class RegistrationApplicationResponse (
    val id: UUID,
    val intent: String,
    val state: String,
    val wrpId: String,
    val submittedBy: UUID,
    val submittedByName: String,
    val rejectionReason: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
){
    companion object {
        fun from(
            application: RegistrationApplication
        ): RegistrationApplicationResponse =
            RegistrationApplicationResponse(
                id = application.id,
                intent = application.intent.name.lowercase(),
                state = application.state.name.lowercase(),
                wrpId = application.wrpId,
                submittedBy = application.submittedByInternalId,
                submittedByName = application.submittedByName,
                rejectionReason = application.rejectionReason,
                createdAt = application.createdAt,
                updatedAt = application.updatedAt,
            )
    }
}