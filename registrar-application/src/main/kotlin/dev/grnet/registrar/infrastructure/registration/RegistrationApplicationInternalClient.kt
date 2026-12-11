package dev.grnet.registrar.infrastructure.registration

import dev.grnet.registrar.application.RegistrationApplicationReviewPort
import dev.grnet.registrar.application.ReviewFailed
import dev.grnet.registrar.application.ReviewFailure
import dev.grnet.registrar.application.ReviewResult
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.util.UUID

class RegistrationApplicationInternalClient(
    private val client: RestClient,
) : RegistrationApplicationReviewPort {
    override fun review(
        id: UUID,
        accessToken: String,
    ): ReviewResult =
        call {
            client
                .get()
                .uri("/internal/registrar/applications/{id}", id)
                .headers { it.setBearerAuth(accessToken) }
                .retrieve()
                .body(ReviewResult::class.java)
                ?: throw ReviewFailed(ReviewFailure.UPSTREAM_FAILURE)
        }

    override fun reject(
        id: UUID,
        reason: String,
        accessToken: String,
    ) {
        call {
            client
                .post()
                .uri("/internal/registrar/applications/{id}/reject", id)
                .headers { it.setBearerAuth(accessToken) }
                .body(mapOf("reason" to reason))
                .retrieve()
                .toBodilessEntity()
        }
    }

    override fun accept(
        id: UUID,
        accessToken: String,
    ) {
        call {
            client
                .post()
                .uri("/internal/registrar/applications/{id}/accept", id)
                .headers { it.setBearerAuth(accessToken) }
                .retrieve()
                .toBodilessEntity()
        }
    }

    private fun <T> call(request: () -> T): T =
        try {
            request()
        } catch (error: RestClientResponseException) {
            throw ReviewFailed(
                when (error.statusCode.value()) {
                    400 -> ReviewFailure.INVALID_REQUEST
                    401 -> ReviewFailure.UNAUTHENTICATED
                    403 -> ReviewFailure.FORBIDDEN
                    404 -> ReviewFailure.MISSING
                    409 -> ReviewFailure.CONFLICT
                    else -> ReviewFailure.UPSTREAM_FAILURE
                },
            )
        } catch (_: RestClientException) {
            throw ReviewFailed(ReviewFailure.UPSTREAM_FAILURE)
        }
}
