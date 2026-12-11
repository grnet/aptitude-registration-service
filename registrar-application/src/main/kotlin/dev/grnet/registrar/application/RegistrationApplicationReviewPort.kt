package dev.grnet.registrar.application

import java.util.UUID

data class ReviewResult(
    val applicationId: UUID,
    val wrpId: String,
    val intent: String,
    val state: String,
    val submittedDataJson: String?,
    val rejectionReason: String?,
)

enum class ReviewFailure {
    INVALID_REQUEST,
    UNAUTHENTICATED,
    FORBIDDEN,
    MISSING,
    CONFLICT,
    UPSTREAM_FAILURE,
}

class ReviewFailed(
    val failure: ReviewFailure,
) : RuntimeException()

interface RegistrationApplicationReviewPort {
    fun review(
        id: UUID,
        accessToken: String,
    ): ReviewResult

    fun accept(
        id: UUID,
        accessToken: String,
    )

    fun reject(
        id: UUID,
        reason: String,
        accessToken: String,
    )
}
