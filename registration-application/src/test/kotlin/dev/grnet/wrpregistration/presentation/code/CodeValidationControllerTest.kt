package dev.grnet.wrpregistration.presentation.code

import dev.grnet.wrpregistration.application.code.CodeValidationResult
import dev.grnet.wrpregistration.application.code.CodeValidationService
import dev.grnet.wrpregistration.application.code.InvalidValidationCode
import dev.grnet.wrpregistration.application.code.ValidateCodeCommand
import dev.grnet.wrpregistration.application.code.ValidationCodeKind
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

@WebMvcTest(CodeValidationController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
)
class CodeValidationControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var codeValidationService: CodeValidationService

        @Test
        fun `validates registration code without authentication`() {
            expectResult(
                code = "registration-code",
                result =
                    CodeValidationResult(
                        kind = ValidationCodeKind.REGISTRATION,
                    ),
            )

            performValidation("registration-code")
                .andExpect(status().isOk)
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.kind").value("registration"))

            verifyCommand("registration-code")
        }

        @Test
        fun `invalid unavailable or used code returns generic bad request`() {
            val command = ValidateCodeCommand("invalid-code")
            Mockito
                .`when`(
                    codeValidationService.validate(command),
                ).thenThrow(InvalidValidationCode())

            performValidation("invalid-code")
                .andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(jsonPath("$.status").value(400))
                .andExpect(
                    jsonPath("$.type")
                        .value("urn:problem:invalid-validation-code"),
                ).andExpect(jsonPath("$.title").value("Invalid validation code"))
                .andExpect(
                    jsonPath("$.detail").value(
                        "The validation code is invalid, expired, " +
                            "already used, or otherwise unavailable.",
                    ),
                )

            Mockito.verify(codeValidationService).validate(command)
        }

        @Test
        fun `missing code field is rejected before service call`() {
            mockMvc
                .perform(
                    post("/api/v1/codes/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"),
                ).andExpect(status().isBadRequest)

            Mockito.verifyNoInteractions(codeValidationService)
        }

        private fun expectResult(
            code: String,
            result: CodeValidationResult,
        ) {
            Mockito
                .`when`(
                    codeValidationService.validate(
                        ValidateCodeCommand(code),
                    ),
                ).thenReturn(result)
        }

        private fun performValidation(code: String) =
            mockMvc.perform(
                post("/api/v1/codes/validate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "code": "$code"
                        }
                        """.trimIndent(),
                    ),
            )

        private fun verifyCommand(code: String) {
            Mockito.verify(codeValidationService).validate(
                ValidateCodeCommand(code),
            )
        }
    }
