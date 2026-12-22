package dev.grnet.wrpregistration.infrastructure.identity

import dev.grnet.wrpregistration.application.representative.NewRepresentativeIdentity
import dev.grnet.wrpregistration.application.representative.RepresentativeEmailAlreadyExists
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity
import org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import java.net.URI
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class KeycloakRepresentativeIdentityProviderTest {
    private lateinit var server: MockRestServiceServer
    private lateinit var provider: KeycloakRepresentativeIdentityProvider
    private var tokenRequests = 0

    @BeforeEach
    fun setUp() {
        val builder =
            RestClient
                .builder()
                .baseUrl("https://identity.example.org")
        server = MockRestServiceServer.bindTo(builder).build()
        provider =
            KeycloakRepresentativeIdentityProvider(
                restClient = builder.build(),
                realm = "wrp-registry",
                accessTokenProvider = {
                    tokenRequests += 1
                    "admin-access-token"
                },
            )
    }

    @Test
    fun `creates disabled unverified representative with permanent password`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users",
                ),
            ).andExpect(method(HttpMethod.POST))
            .andExpect(
                header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer admin-access-token",
                ),
            ).andExpect(
                content().json(
                    """
                    {
                      "username": "representative@example.com",
                      "email": "representative@example.com",
                      "firstName": "Maria",
                      "lastName": "Example",
                      "enabled": false,
                      "emailVerified": false,
                      "credentials": [
                        {
                          "value": "secret-password",
                          "type": "password",
                          "temporary": false
                        }
                      ]
                    }
                    """.trimIndent(),
                    JsonCompareMode.STRICT,
                ),
            ).andRespond(
                withCreatedEntity(
                    URI.create(
                        "https://identity.example.org/admin/realms/" +
                            "wrp-registry/users/$keycloakId",
                    ),
                ),
            )

        val result =
            provider.createUnverifiedRepresentative(
                NewRepresentativeIdentity(
                    email = "representative@example.com",
                    firstName = "Maria",
                    lastName = "Example",
                    password = "secret-password",
                ),
            )

        assertEquals(keycloakId, result)
        assertEquals(1, tokenRequests)
        server.verify()
    }

    @Test
    fun `maps Keycloak creation conflict to existing email`() {
        expectUserCreationFailure(HttpStatus.CONFLICT)

        val failure =
            assertFailsWith<RepresentativeEmailAlreadyExists> {
                provider.createUnverifiedRepresentative(newIdentity())
            }

        assertEquals("representative@example.com", failure.email)
        assertEquals(1, tokenRequests)
        server.verify()
    }

    @Test
    fun `preserves non conflict Keycloak creation errors`() {
        expectUserCreationFailure(HttpStatus.INTERNAL_SERVER_ERROR)

        val failure =
            assertFailsWith<RestClientResponseException> {
                provider.createUnverifiedRepresentative(newIdentity())
            }

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, failure.statusCode)
        assertEquals(1, tokenRequests)
        server.verify()
    }

    @Test
    fun `finds a disabled unverified user left over by a registration`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        expectUserSearch(
            """
            [
              {
                "id": "$keycloakId",
                "username": "bruno-user+1@example.com",
                "email": "bruno-user+1@example.com",
                "enabled": false,
                "emailVerified": false,
                "createdTimestamp": 1766400000000
              }
            ]
            """.trimIndent(),
        )

        val result = provider.findLeftOverUnverifiedRepresentative("bruno-user+1@example.com")

        assertEquals(keycloakId, result)
        assertEquals(1, tokenRequests)
        server.verify()
    }

    @Test
    fun `does not return enabled, verified or missing users as left over`() {
        listOf(
            """[{"id": "${UUID.randomUUID()}", "email": "bruno-user+1@example.com", "enabled": true, "emailVerified": false}]""",
            """[{"id": "${UUID.randomUUID()}", "email": "bruno-user+1@example.com", "enabled": false, "emailVerified": true}]""",
            """[{"id": "${UUID.randomUUID()}", "email": "other@example.com", "enabled": false, "emailVerified": false}]""",
            "[]",
        ).forEach { body ->
            server.reset()
            expectUserSearch(body)

            assertNull(provider.findLeftOverUnverifiedRepresentative("bruno-user+1@example.com"), body)
            server.verify()
        }
    }

    @Test
    fun `deletes an unverified representative through Keycloak Admin API`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        expectUserDeletion(keycloakId, HttpStatus.NO_CONTENT)

        provider.deleteUnverifiedRepresentative(keycloakId)

        server.verify()
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `deleting a representative that no longer exists succeeds`() {
        val keycloakId = UUID.randomUUID()
        expectUserDeletion(keycloakId, HttpStatus.NOT_FOUND)

        provider.deleteUnverifiedRepresentative(keycloakId)

        server.verify()
    }

    @Test
    fun `preserves other Keycloak deletion errors`() {
        val keycloakId = UUID.randomUUID()
        expectUserDeletion(keycloakId, HttpStatus.INTERNAL_SERVER_ERROR)

        val failure =
            assertFailsWith<RestClientResponseException> {
                provider.deleteUnverifiedRepresentative(keycloakId)
            }

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, failure.statusCode)
        server.verify()
    }

    @Test
    fun `verifies current email and enables the account through Keycloak Admin API`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        expectUserUpdate(
            keycloakId = keycloakId,
            expectedJson =
                """
                {
                  "emailVerified": true,
                  "enabled": true
                }
                """.trimIndent(),
        )

        provider.verifyEmail(keycloakId, accountEnabled = true)

        server.verify()
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `verifies email without enabling a deactivated account`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        expectUserUpdate(
            keycloakId = keycloakId,
            expectedJson =
                """
                {
                  "emailVerified": true,
                  "enabled": false
                }
                """.trimIndent(),
        )

        provider.verifyEmail(keycloakId, accountEnabled = false)

        server.verify()
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `replaces names and password of an unverified representative`() {
        val keycloakId =
            UUID.fromString(
                "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
            )
        expectUserUpdate(
            keycloakId = keycloakId,
            expectedJson =
                """
                {
                  "firstName": "Maria New",
                  "lastName": "Example New"
                }
                """.trimIndent(),
        )
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users/$keycloakId/reset-password",
                ),
            ).andExpect(method(HttpMethod.PUT))
            .andExpect(
                header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer admin-access-token",
                ),
            ).andExpect(
                content().json(
                    """
                    {
                      "value": "new-secret-password",
                      "type": "password",
                      "temporary": false
                    }
                    """.trimIndent(),
                    JsonCompareMode.STRICT,
                ),
            ).andRespond(withNoContent())

        provider.replaceUnverifiedRepresentative(
            representativeKeycloakId = keycloakId,
            firstName = "Maria New",
            lastName = "Example New",
            password = "new-secret-password",
        )

        server.verify()
        assertEquals(2, tokenRequests)
    }

    @Test
    fun `rejects blank replacement password before requesting token or HTTP call`() {
        assertFailsWith<IllegalArgumentException> {
            provider.replaceUnverifiedRepresentative(
                representativeKeycloakId = UUID.randomUUID(),
                firstName = "Maria",
                lastName = "Example",
                password = " ",
            )
        }

        server.verify()
        assertEquals(0, tokenRequests)
    }

    @Test
    fun `rejects blank realm`() {
        assertFailsWith<IllegalArgumentException> {
            KeycloakRepresentativeIdentityProvider(
                restClient = RestClient.create(),
                realm = " ",
                accessTokenProvider = { "unused" },
            )
        }
    }

    private fun expectUserUpdate(
        keycloakId: UUID,
        expectedJson: String,
    ) {
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users/$keycloakId",
                ),
            ).andExpect(method(HttpMethod.PUT))
            .andExpect(
                header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer admin-access-token",
                ),
            ).andExpect(
                header(
                    HttpHeaders.CONTENT_TYPE,
                    MediaType.APPLICATION_JSON_VALUE,
                ),
            ).andExpect(
                content().json(
                    expectedJson,
                    JsonCompareMode.STRICT,
                ),
            ).andRespond(withNoContent())
    }

    private fun expectUserSearch(responseJson: String) {
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users?email=bruno-user%2B1%40example.com&exact=true",
                ),
            ).andExpect(method(HttpMethod.GET))
            .andExpect(
                header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer admin-access-token",
                ),
            ).andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON))
    }

    private fun expectUserDeletion(
        keycloakId: UUID,
        status: HttpStatus,
    ) {
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users/$keycloakId",
                ),
            ).andExpect(method(HttpMethod.DELETE))
            .andExpect(
                header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer admin-access-token",
                ),
            ).andRespond(withStatus(status))
    }

    private fun expectUserCreationFailure(status: HttpStatus) {
        server
            .expect(
                requestTo(
                    "https://identity.example.org/admin/realms/" +
                        "wrp-registry/users",
                ),
            ).andExpect(method(HttpMethod.POST))
            .andRespond(withStatus(status))
    }

    private fun newIdentity(): NewRepresentativeIdentity =
        NewRepresentativeIdentity(
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            password = "secret-password",
        )
}
