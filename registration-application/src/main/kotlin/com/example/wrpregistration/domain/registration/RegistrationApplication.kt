package com.example.wrpregistration.domain.registration

import java.time.Instant
import java.util.UUID

data class RegistrationApplication (
    val id: UUID,
    val organizationInternalId: UUID,
    val intent: ApplicationIntent,
    val state: ApplicationState,
    val wrpId: String,
    val submittedByInternalId: UUID,
    val submittedByName: String,
    val rejectionReason: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
){
    init {
        require(wrpId.isNotEmpty()) {
            "WRP ID must not be empty"
        }
        require(submittedByName.isNotEmpty()) {
            "Submitted-by name must not be empty"
        }
        require(!updatedAt.isBefore(createdAt)) {
            "Updated time cannot be before creation time"
        }
        require(
            (state == ApplicationState.REJECTED) ==
                    (rejectionReason != null),
        ) {
            "Rejection reason must exist only for rejected applications"
        }
    }

    fun withdraw(withdrawnAt: Instant): RegistrationApplication {
        require(!withdrawnAt.isBefore(updatedAt)){
            "Withdrawal time cannot be before the last update"
        }

        return copy(
            state = state.transitionTo(ApplicationState.WITHDRAWN),
            updatedAt = withdrawnAt
        )
    }
}