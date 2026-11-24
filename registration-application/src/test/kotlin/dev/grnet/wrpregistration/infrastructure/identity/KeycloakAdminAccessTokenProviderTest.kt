package dev.grnet.wrpregistration.infrastructure.identity

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeycloakAdminAccessTokenProviderTest {
    private val initialTime = Instant.parse("2026-11-01T12:00:00Z")
    private lateinit var clock: MutableClock
    private lateinit var server: MockRestServiceServer
    private lateinit var provider: KeycloakAdminAccessTokenProvider

    @BeforeEach
    fun setUp() {
        clock = MutableClock(initialTime)
        val builder =
            RestClient
                .builder()
                .baseUrl("https://identity.example.org")
        server = MockRestServiceServer.bindTo(builder).build()
        provider =
            KeycloakAdminAccessTokenProvider(
                restClient = builder.build(),
                properties = properties(),
                clock = clock,
            )
    }

    @Test
    fun `requests token with client credentials form`() {
        expectTokenRequest(
            token = "first-token",
            expiresIn = 300,
        )

        val token = provider.getAccessToken()

        assertEquals("first-token", token)
        server.verify()
    }

    @Test
    fun `reuses token while it remains safely valid`() {
        expectTokenRequest(
            token = "cached-token",
            expiresIn = 300,
        )

        val first = provider.getAccessToken()
        clock.advanceSeconds(269)
        val second = provider.getAccessToken()

        assertEquals("cached-token", first)
        assertEquals("cached-token", second)
        server.verify()
    }

    @Test
    fun `refreshes token when safe lifetime is reached`() {
        expectTokenRequest(
            token = "first-token",
            expiresIn = 100,
        )
        expectTokenRequest(
            token = "refreshed-token",
            expiresIn = 100,
        )

        assertEquals("first-token", provider.getAccessToken())
        clock.advanceSeconds(90)
        assertEquals("refreshed-token", provider.getAccessToken())
        server.verify()
    }

    @Test
    fun `rejects empty token response`() {
        server
            .expect(tokenEndpoint())
            .andRespond(withNoContent())

        assertFailsWith<IllegalStateException> {
            provider.getAccessToken()
        }

        server.verify()
    }

    @Test
    fun `rejects blank access token`() {
        expectTokenRequest(
            token = " ",
            expiresIn = 300,
        )

        assertFailsWith<IllegalArgumentException> {
            provider.getAccessToken()
        }

        server.verify()
    }

    @Test
    fun `rejects non-positive token lifetime`() {
        expectTokenRequest(
            token = "token",
            expiresIn = 0,
        )

        assertFailsWith<IllegalArgumentException> {
            provider.getAccessToken()
        }

        server.verify()
    }

    @Test
    fun `properties reject invalid configuration`() {
        assertFailsWith<IllegalArgumentException> {
            properties(
                serverUrl = URI.create("/keycloak"),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            properties(clientSecret = " ")
        }
    }

    private fun expectTokenRequest(
        token: String,
        expiresIn: Long,
    ) {
        val expectedForm =
            LinkedMultiValueMap<String, String>().apply {
                add("grant_type", "client_credentials")
                add("client_id", "wrp-registration-service")
                add("client_secret", "test-client-secret")
            }

        server
            .expect(tokenEndpoint())
            .andExpect(method(HttpMethod.POST))
            .andExpect(
                header(
                    HttpHeaders.CONTENT_TYPE,
                    MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                ),
            ).andExpect(content().formData(expectedForm))
            .andRespond(
                withSuccess(
                    """
                    {
                      "access_token": "$token",
                      "expires_in": $expiresIn
                    }
                    """.trimIndent(),
                    MediaType.APPLICATION_JSON,
                ),
            )
    }

    private fun tokenEndpoint() =
        requestTo(
            "https://identity.example.org/realms/" +
                "wrp-registry/protocol/openid-connect/token",
        )

    private fun properties(
        serverUrl: URI = URI.create("https://identity.example.org"),
        clientSecret: String = "test-client-secret",
    ): KeycloakAdminProperties =
        KeycloakAdminProperties(
            serverUrl = serverUrl,
            realm = "wrp-registry",
            clientId = "wrp-registration-service",
            clientSecret = clientSecret,
        )
}

private class MutableClock(
    private var current: Instant,
) : Clock() {
    override fun instant(): Instant = current

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = Clock.fixed(current, zone)

    fun advanceSeconds(seconds: Long) {
        current = current.plusSeconds(seconds)
    }
}
