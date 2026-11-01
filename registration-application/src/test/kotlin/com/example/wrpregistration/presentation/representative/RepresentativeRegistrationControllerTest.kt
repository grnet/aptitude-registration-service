package com.example.wrpregistration.presentation.representative

import com.example.wrpregistration.application.representative.RegisterRepresentativeCommand
import com.example.wrpregistration.application.representative.RepresentativeEmailAlreadyExists
import com.example.wrpregistration.application.representative.RepresentativeRegistrationService
import com.example.wrpregistration.configuration.SecurityConfiguration
import com.example.wrpregistration.presentation.error.ApiExceptionHandler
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
)
class RepresentativeRegistrationControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
) {

    @MockitoBean
    lateinit var registrationService: RepresentativeRegistrationService

    @Test
    fun `accepts public representative registration without a response body`() {
        mockMvc.perform(
            post("/api/v1/representatives")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validRequest),
        )
            .andExpect(status().isAccepted)
            .andExpect(content().string(""))

        val invocation = Mockito.mockingDetails(registrationService)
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
        )
            .andExpect(status().isBadRequest)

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
                .andExpect(status().isBadRequest)
        }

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
        )
            .andExpect(status().isBadRequest)

        Mockito.verifyNoInteractions(registrationService)
    }

    @Test
    fun `rejects malformed JSON before registration`() {
        performRegistration("{not-json")
            .andExpect(status().isBadRequest)

        Mockito.verifyNoInteractions(registrationService)
    }

    @Test
    fun `rejects non JSON content before registration`() {
        mockMvc.perform(
            post("/api/v1/representatives")
                .contentType(MediaType.TEXT_PLAIN)
                .content("registration"),
        )
            .andExpect(status().isUnsupportedMediaType)

        Mockito.verifyNoInteractions(registrationService)
    }

    @Test
    fun `existing representative email returns conflict problem`() {
        Mockito.doThrow(
            RepresentativeEmailAlreadyExists("maria@example.com"),
        ).`when`(registrationService).register(anyNonNull())

        performRegistration(validRequest)
            .andExpect(status().isConflict)
            .andExpect(
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
            )
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(
                jsonPath("$.type").value(
                    "urn:problem:representative-email-already-exists",
                ),
            )
            .andExpect(
                jsonPath("$.title").value(
                    "Representative email already exists",
                ),
            )
            .andExpect(
                jsonPath("$.detail").value(
                    "A Representative with this email address " +
                        "already exists.",
                ),
            )
            .andExpect(
                content().string(
                    org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(
                            "maria@example.com",
                        ),
                    ),
                ),
            )
    }

    private fun performRegistration(
        requestJson: String,
    ) =
        mockMvc.perform(
            post("/api/v1/representatives")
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
