package dev.grnet.wrpregistration.infrastructure.identity

import dev.grnet.wrpregistration.application.representative.NewRepresentativeIdentity
import dev.grnet.wrpregistration.application.representative.RepresentativeEmailAlreadyExists
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import java.util.UUID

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

    override fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID {
        val response =
            try {
                restClient
                    .post()
                    .uri(
                        "/admin/realms/{realm}/users",
                        realm,
                    ).headers { headers ->
                        headers.setBearerAuth(accessTokenProvider())
                    }.contentType(MediaType.APPLICATION_JSON)
                    .body(
                        KeycloakUserCreation(
                            username = identity.email,
                            email = identity.email,
                            firstName = identity.firstName,
                            lastName = identity.lastName,
                            credentials =
                                listOf(
                                    KeycloakPasswordCredential(
                                        value = identity.password,
                                    ),
                                ),
                        ),
                    ).retrieve()
                    .toBodilessEntity()
            } catch (exception: RestClientResponseException) {
                if (exception.statusCode == HttpStatus.CONFLICT) {
                    throw RepresentativeEmailAlreadyExists(identity.email)
                }

                throw exception
            }

        val location =
            checkNotNull(response.headers.location) {
                "Keycloak user creation response has no Location header"
            }
        val userId =
            location.path
                .trimEnd('/')
                .substringAfterLast('/')

        return runCatching {
            UUID.fromString(userId)
        }.getOrElse {
            throw IllegalStateException(
                "Keycloak returned an invalid user identifier",
                it,
            )
        }
    }

    override fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    ) {
        require(firstName.isNotBlank()) {
            "New Keycloak first name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "New Keycloak last name must not be blank"
        }
        require(password.isNotBlank()) {
            "New Keycloak password must not be blank"
        }

        updateUser(
            representativeKeycloakId = representativeKeycloakId,
            request =
                NameUpdate(
                    firstName = firstName,
                    lastName = lastName,
                ),
        )

        restClient
            .put()
            .uri(
                "/admin/realms/{realm}/users/{userId}/reset-password",
                realm,
                representativeKeycloakId,
            ).headers { headers ->
                headers.setBearerAuth(accessTokenProvider())
            }.contentType(MediaType.APPLICATION_JSON)
            .body(KeycloakPasswordCredential(value = password))
            .retrieve()
            .toBodilessEntity()
    }

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ) {
        updateUser(
            representativeKeycloakId = representativeKeycloakId,
            request =
                EmailVerificationUpdate(
                    enabled = accountEnabled,
                ),
        )
    }

    override fun changeNames(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
    ) {
        require(firstName.isNotBlank()) {
            "New Keycloak first name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "New Keycloak last name must not be blank"
        }

        updateUser(
            representativeKeycloakId = representativeKeycloakId,
            request =
                NameUpdate(
                    firstName = firstName,
                    lastName = lastName,
                ),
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
            request =
                VerifiedEmailUpdate(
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
            ).headers { headers ->
                headers.setBearerAuth(accessTokenProvider())
            }.contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .toBodilessEntity()
    }
}

private data class EmailVerificationUpdate(
    val enabled: Boolean,
    val emailVerified: Boolean = true,
)

private data class NameUpdate(
    val firstName: String,
    val lastName: String,
)

private data class VerifiedEmailUpdate(
    val email: String,
    val emailVerified: Boolean = true,
)

private data class KeycloakUserCreation(
    val username: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val enabled: Boolean = false,
    val emailVerified: Boolean = false,
    val credentials: List<KeycloakPasswordCredential>,
)

private class KeycloakPasswordCredential(
    val value: String,
    val type: String = "password",
    val temporary: Boolean = false,
) {
    override fun toString(): String =
        "KeycloakPasswordCredential(" +
            "value=[REDACTED], " +
            "type=$type, " +
            "temporary=$temporary)"
}
