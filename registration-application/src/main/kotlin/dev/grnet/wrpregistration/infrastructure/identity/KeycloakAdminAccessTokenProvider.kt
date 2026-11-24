package dev.grnet.wrpregistration.infrastructure.identity

import com.fasterxml.jackson.annotation.JsonProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.MediaType
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import java.net.URI
import java.time.Clock
import java.time.Instant

@ConfigurationProperties("wrp.keycloak-admin")
data class KeycloakAdminProperties(
    val serverUrl: URI,
    val realm: String,
    val clientId: String,
    val clientSecret: String,
) {
    init {
        require(serverUrl.isAbsolute) {
            "Keycloak server URL must be absolute"
        }
        require(realm.isNotBlank()) {
            "Keycloak realm must not be blank"
        }
        require(clientId.isNotBlank()) {
            "Keycloak admin client ID must not be blank"
        }
        require(clientSecret.isNotBlank()) {
            "Keycloak admin client secret must not be blank"
        }
    }
}

class KeycloakAdminAccessTokenProvider(
    private val restClient: RestClient,
    private val properties: KeycloakAdminProperties,
    private val clock: Clock = Clock.systemUTC(),
) {
    private var cachedToken: CachedAccessToken? = null

    @Synchronized
    fun getAccessToken(): String {
        val now = clock.instant()
        val cached = cachedToken

        if (cached != null && now.isBefore(cached.refreshAt)) {
            return cached.value
        }

        return requestAccessToken()
    }

    private fun requestAccessToken(): String {
        val form =
            LinkedMultiValueMap<String, String>().apply {
                add("grant_type", "client_credentials")
                add("client_id", properties.clientId)
                add("client_secret", properties.clientSecret)
            }

        val response =
            checkNotNull(
                restClient
                    .post()
                    .uri(
                        "/realms/{realm}/protocol/openid-connect/token",
                        properties.realm,
                    ).contentType(
                        MediaType.APPLICATION_FORM_URLENCODED,
                    ).body(form)
                    .retrieve()
                    .body(KeycloakAccessTokenResponse::class.java),
            ) {
                "Keycloak returned an empty token response"
            }

        require(response.accessToken.isNotBlank()) {
            "Keycloak returned an empty access token"
        }
        require(response.expiresIn > 0) {
            "Keycloak returned an invalid token lifetime"
        }

        val receivedAt = clock.instant()
        val refreshSkew =
            minOf(
                30L,
                response.expiresIn / 10,
            )
        val usableSeconds =
            (response.expiresIn - refreshSkew).coerceAtLeast(1)

        cachedToken =
            CachedAccessToken(
                value = response.accessToken,
                refreshAt = receivedAt.plusSeconds(usableSeconds),
            )

        return response.accessToken
    }
}

private data class KeycloakAccessTokenResponse(
    @field:JsonProperty("access_token")
    val accessToken: String,
    @field:JsonProperty("expires_in")
    val expiresIn: Long,
)

private data class CachedAccessToken(
    val value: String,
    val refreshAt: Instant,
)
