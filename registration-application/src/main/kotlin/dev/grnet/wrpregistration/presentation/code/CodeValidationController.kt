package dev.grnet.wrpregistration.presentation.code

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.code.CodeValidationResult
import dev.grnet.wrpregistration.application.code.CodeValidationService
import dev.grnet.wrpregistration.application.code.ValidateCodeCommand
import dev.grnet.wrpregistration.application.code.ValidationCodeKind
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class ValidateCodeRequest(
    val code: String,
)

data class CodeValidationResponse(
    val kind: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val organizationId: String? = null,
) {
    companion object {
        fun from(result: CodeValidationResult): CodeValidationResponse =
            CodeValidationResponse(
                kind =
                    when (result.kind) {
                        ValidationCodeKind.REGISTRATION ->
                            "registration"

                        ValidationCodeKind.EMAIL_CHANGE ->
                            "emailChange"

                        ValidationCodeKind.INVITATION ->
                            "invitation"
                    },
                organizationId = result.organizationId,
            )
    }
}

@RestController
@RequestMapping("/api/v1/codes")
class CodeValidationController(
    private val codeValidationService: CodeValidationService,
) {
    /** Validates and consumes a registration-related code. */
    @PostMapping(
        path = ["/validate"],
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun validateCode(
        @RequestBody request: ValidateCodeRequest,
    ): CodeValidationResponse {
        val result =
            codeValidationService.validate(
                ValidateCodeCommand(
                    code = request.code,
                ),
            )

        return CodeValidationResponse.from(result)
    }
}
