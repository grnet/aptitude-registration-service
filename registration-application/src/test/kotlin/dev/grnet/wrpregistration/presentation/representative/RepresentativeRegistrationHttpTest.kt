package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.representative.RepresentativeRegistrationService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.core.env.Environment
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Calls the public registration endpoints through a real servlet
 * container, without a token.
 *
 * MockMvc does not perform the servlet `/error` dispatch, so it cannot
 * show the bug where an anonymous invalid request received `401`
 * instead of `400`. This test can.
 */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RepresentativeRegistrationHttpTest
    @Autowired
    constructor(
        private val environment: Environment,
    ) {
        @MockitoBean
        lateinit var registrationService: RepresentativeRegistrationService

        private val client = HttpClient.newHttpClient()

        @Test
        fun `valid anonymous registration is accepted`() {
            val response =
                postRegistration(
                    """
                    {
                      "email": "maria@example.com",
                      "firstName": "Maria",
                      "lastName": "Example",
                      "password": "secret-password"
                    }
                    """.trimIndent(),
                )

            assertEquals(202, response.statusCode())
        }

        @Test
        fun `invalid anonymous registrations get 400 problem responses that name the problem`() {
            mapOf(
                """{"email":"abc","firstName":"A","lastName":"B","password":"secret-password"}"""
                    to "Invalid or missing fields: email.",
                """{"email":"x@example.com","firstName":"A","password":"secret-password"}"""
                    to "Missing or invalid field: lastName.",
                """{"email":"x@example.com","firstName":"A","lastName":"B","password":""}"""
                    to "Invalid or missing fields: password.",
                """{"email": "x@example.com", "firstName": """
                    to "The request body is not valid JSON.",
            ).forEach { (body, expectedDetail) ->
                val response = postRegistration(body)

                assertEquals(400, response.statusCode(), body)
                assertEquals(
                    "application/problem+json",
                    response.headers().firstValue("Content-Type").orElse(""),
                    body,
                )
                assertTrue(
                    response.body().contains(
                        RegistrationRequestExceptionHandler
                            .INVALID_REGISTRATION_REQUEST,
                    ),
                    body,
                )
                assertTrue(response.body().contains(expectedDetail), body)
                assertTrue(
                    !response.body().contains("secret-password"),
                    body,
                )
            }
        }

        @Test
        fun `unexpected registration failure gets 500 instead of 401`() {
            Mockito
                .doThrow(IllegalStateException("unexpected failure"))
                .`when`(registrationService)
                .register(anyNonNull())

            val response =
                postRegistration(
                    """
                    {
                      "email": "maria@example.com",
                      "firstName": "Maria",
                      "lastName": "Example",
                      "password": "secret-password"
                    }
                    """.trimIndent(),
                )

            assertEquals(500, response.statusCode())
            assertTrue(!response.body().contains("secret-password"))
        }

        @Test
        fun `invalid anonymous code validation gets a 400 problem response`() {
            val response = post("/api/v1/codes/validate", """{"code": """)

            assertEquals(400, response.statusCode())
            assertEquals(
                "application/problem+json",
                response.headers().firstValue("Content-Type").orElse(""),
            )
            assertTrue(response.body().contains("The request body is not valid JSON."))
        }

        private fun postRegistration(body: String): HttpResponse<String> = post("/api/v1/users", body)

        private fun post(
            path: String,
            body: String,
        ): HttpResponse<String> {
            val port = environment.getRequiredProperty("local.server.port")
            val request =
                HttpRequest
                    .newBuilder()
                    .uri(URI.create("http://localhost:$port$path"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()

            return client.send(request, HttpResponse.BodyHandlers.ofString())
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }

@Suppress("UNCHECKED_CAST")
private fun <T> anyNonNull(): T {
    Mockito.any<T>()
    return null as T
}
