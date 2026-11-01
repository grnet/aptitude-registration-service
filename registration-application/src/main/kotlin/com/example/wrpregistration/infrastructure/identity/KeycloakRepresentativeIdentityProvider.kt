package com.example.wrpregistration.infrastructure.identity

import com.example.wrpregistration.application.representative.RepresentativeIdentityProvider
import java.util.UUID
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient

class KeycloakRepresentativeIdentityProvider(
    private val restClient: RestClient,
    private val realm: String,
    private val accessTokenProvider: () -> String,
) : RepresentativeIdentityProvider {

    init {
        require(realm.isNotBlank()) {
            "Keycloak realm must not be blank"
        }
    }

    override fun verifyEmail(
        representativeKeycloakId: UUID,
    ) {
        updateUser(
            representativeKeycloakId = representativeKeycloakId,
            request = EmailVerificationUpdate(),
        )
    }

    override fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    ) {
        require(newEmail.isNotBlank()) {
            "New Keycloak email must not be blank"
        }

        updateUser(
            representativeKeycloakId = representativeKeycloakId,
            request = VerifiedEmailUpdate(
                email = newEmail,
            ),
        )
    }

    private fun updateUser(
        representativeKeycloakId: UUID,
        request: Any,
    ) {
        restClient
            .put()
            .uri(
                "/admin/realms/{realm}/users/{userId}",
                realm,
                representativeKeycloakId,
            )
            .headers { headers ->
                headers.setBearerAuth(accessTokenProvider())
            }
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .toBodilessEntity()
    }
}

private data class EmailVerificationUpdate(
    val emailVerified: Boolean = true,
)

private data class VerifiedEmailUpdate(
    val email: String,
    val emailVerified: Boolean = true,
)