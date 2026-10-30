package com.example.wrpregistration.presentation.registration

import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.application.registration.RegistrationApplicationPage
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

data class RegistrationApplicationPageResponse(
    val items: List<RegistrationApplicationResponse>,
    val total: Long,
    val limit: Int,
    val offset: Int,
) {
    companion object {
        fun from(
            page: RegistrationApplicationPage,
        ): RegistrationApplicationPageResponse =
            RegistrationApplicationPageResponse(
                items = page.items.map {
                    RegistrationApplicationResponse.from(it)
                },
                total = page.total,
                limit = page.limit,
                offset = page.offset,
            )
    }
}