package dev.grnet.registrar.application

import java.util.UUID

class RegistrarReviewService(
    private val reviewPort: RegistrationApplicationReviewPort,
) {
    fun review(
        id: UUID,
        accessToken: String,
    ): ReviewResult = reviewPort.review(id, accessToken)

    fun reject(
        id: UUID,
        reason: String,
        accessToken: String,
    ) {
        if (reason.isBlank() || reason.length > 4000) {
            throw ReviewFailed(ReviewFailure.INVALID_REQUEST)
        }
        reviewPort.reject(id, reason, accessToken)
    }

    fun accept(
        id: UUID,
        accessToken: String,
    ) {
        reviewPort.accept(id, accessToken)
    }
}
