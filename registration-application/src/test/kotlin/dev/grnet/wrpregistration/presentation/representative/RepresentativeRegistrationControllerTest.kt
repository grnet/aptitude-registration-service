package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import dev.grnet.wrpregistration.application.representative.RegisterRepresentativeCommand
import dev.grnet.wrpregistration.application.representative.RepresentativeEmailAlreadyExists
import dev.grnet.wrpregistration.application.representative.RepresentativeRegistrationService
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.presentation.error.ApiExceptionHandler
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(RepresentativeRegistrationController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
    RegistrationRequestExceptionHandler::class,
)
class RepresentativeRegistrationControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var registrationService: RepresentativeRegistrationService

        @Test
        fun `accepts public representative registration without a response body`() {
            mockMvc
                .perform(
                    post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest),
                ).andExpect(status().isAccepted)
                .andExpect(content().string(""))

            val invocation =
                Mockito
                    .mockingDetails(registrationService)
                    .invocations
                    .single()
            val command =
                invocation.arguments.single() as RegisterRepresentativeCommand
            kotlin.test.assertEquals("maria@example.com", command.email)
            kotlin.test.assertEquals("Maria", command.firstName)
            kotlin.test.assertEquals("Example", command.lastName)
            kotlin.test.assertEquals("secret-password", command.password)
        }

        @Test
        fun `rejects invalid email before registration`() {
            performRegistration(
                validRequest.replace(
                    "maria@example.com",
                    "not-an-email",
                ),
            ).andExpectInvalidRegistrationRequest()
                .andExpect(
                    jsonPath("$.detail").value("Invalid or missing fields: email."),
                )

            Mockito.verifyNoInteractions(registrationService)
        }

        @Test
        fun `rejects blank required fields before registration`() {
            listOf(
                validRequest.replace("maria@example.com", " "),
                validRequest.replace("Maria", " "),
                validRequest.replace("Example", " "),
                validRequest.replace("secret-password", " "),
            ).forEach { requestJson ->
                performRegistration(requestJson)
                    .andExpectInvalidRegistrationRequest()
            }

            performRegistration(validRequest.replace("secret-password", " "))
                .andExpect(
                    jsonPath("$.detail").value("Invalid or missing fields: password."),
                )
            performRegistration(validRequest.replace("Maria", " "))
                .andExpect(
                    jsonPath("$.detail").value("Invalid or missing fields: firstName."),
                )

            Mockito.verifyNoInteractions(registrationService)
        }

        @Test
        fun `rejects missing required field before registration`() {
            performRegistration(
                """
                {
                  "email": "maria@example.com",
                  "firstName": "Maria",
                  "password": "secret-password"
                }
                """.trimIndent(),
            ).andExpectInvalidRegistrationRequest()
                .andExpect(
                    jsonPath("$.detail").value("Missing or invalid field: lastName."),
                )

            Mockito.verifyNoInteractions(registrationService)
        }

        @Test
        fun `rejects malformed JSON before registration`() {
            performRegistration("{not-json")
                .andExpectInvalidRegistrationRequest()
                .andExpect(
                    jsonPath("$.detail").value("The request body is not valid JSON."),
                )

            Mockito.verifyNoInteractions(registrationService)
        }

        @Test
        fun `rejects non JSON content before registration`() {
            mockMvc
                .perform(
                    post("/api/v1/users")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("registration"),
                ).andExpect(status().isUnsupportedMediaType)

            Mockito.verifyNoInteractions(registrationService)
        }

        @Test
        fun `existing representative email returns conflict problem`() {
            Mockito
                .doThrow(
                    RepresentativeEmailAlreadyExists("maria@example.com"),
                ).`when`(registrationService)
                .register(anyNonNull())

            performRegistration(validRequest)
                .andExpect(status().isConflict)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(jsonPath("$.status").value(409))
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:representative-email-already-exists",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Representative email already exists",
                    ),
                ).andExpect(
                    jsonPath("$.detail").value(
                        "A Representative with this email address " +
                            "already exists.",
                    ),
                ).andExpect(
                    content().string(
                        org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString(
                                "maria@example.com",
                            ),
                        ),
                    ),
                )
        }

        @Test
        fun `registration email failure returns service unavailable problem`() {
            Mockito
                .doThrow(
                    ValidationCodeDeliveryFailure(IllegalStateException("mail server down")),
                ).`when`(registrationService)
                .register(anyNonNull())

            performRegistration(validRequest)
                .andExpect(status().isServiceUnavailable)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(jsonPath("$.status").value(503))
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:registration-email-unavailable",
                    ),
                ).andExpect(
                    jsonPath("$.detail").value(
                        "The registration code could not be emailed. Please try again later.",
                    ),
                ).andExpect(
                    content().string(
                        org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString(
                                "mail server down",
                            ),
                        ),
                    ),
                )
        }

        private fun org.springframework.test.web.servlet.ResultActions.andExpectInvalidRegistrationRequest() =
            andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(jsonPath("$.status").value(400))
                .andExpect(
                    jsonPath("$.type").value(
                        RegistrationRequestExceptionHandler
                            .INVALID_REGISTRATION_REQUEST,
                    ),
                ).andExpect(
                    jsonPath("$.title").value("Invalid registration request"),
                ).andExpect(
                    content().string(
                        org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString(
                                "secret-password",
                            ),
                        ),
                    ),
                )

        private fun performRegistration(requestJson: String) =
            mockMvc.perform(
                post("/api/v1/users")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson),
            )

        private companion object {
            val validRequest =
                """
                {
                  "email": "maria@example.com",
                  "firstName": "Maria",
                  "lastName": "Example",
                  "password": "secret-password"
                }
                """.trimIndent()
        }
    }

@Suppress("UNCHECKED_CAST")
private fun <T> anyNonNull(): T {
    Mockito.any<T>()
    return null as T
}
