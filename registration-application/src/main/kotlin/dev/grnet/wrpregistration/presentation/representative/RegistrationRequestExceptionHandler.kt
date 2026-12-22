package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import dev.grnet.wrpregistration.presentation.code.CodeValidationController
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import tools.jackson.core.exc.StreamReadException
import tools.jackson.databind.exc.MismatchedInputException
import java.net.URI

/**
 * Turns invalid requests to the public registration endpoints
 * (`POST /users`, `POST /codes/validate`) into `400` problem responses.
 *
 * Without these handlers Spring reports the error through the `/error`
 * dispatch. That path requires authentication, so the anonymous caller
 * received `401` with an empty body instead of `400`.
 *
 * The detail never echoes submitted values (the body contains a password).
 */
@RestControllerAdvice(
    assignableTypes = [RepresentativeRegistrationController::class, CodeValidationController::class],
)
@Order(Ordered.HIGHEST_PRECEDENCE)
class RegistrationRequestExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleInvalidFields(exception: MethodArgumentNotValidException): ProblemDetail {
        val fields =
            exception.bindingResult.fieldErrors
                .map { it.field }
                .distinct()
                .sorted()

        return invalidRegistrationRequest(
            detail = "Invalid or missing fields: ${fields.joinToString(", ")}.",
        )
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadableBody(exception: HttpMessageNotReadableException): ProblemDetail =
        invalidRegistrationRequest(
            detail = describeUnreadableBody(exception),
        )

    @ExceptionHandler(RegistrationOrganizationUnavailable::class)
    fun handleRegistrationOrganizationUnavailable(): ProblemDetail =
        ProblemDetail
            .forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "The registration email is not associated with an eligible Organization.",
            ).apply {
                title = "Registration Organization unavailable"
                type = URI.create("urn:problem:registration-organization-unavailable")
            }

    @ExceptionHandler(ValidationCodeDeliveryFailure::class)
    fun handleValidationCodeDeliveryFailure(exception: ValidationCodeDeliveryFailure): ProblemDetail {
        logger.warn("Registration code could not be emailed", exception)
        return ProblemDetail
            .forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The registration code could not be emailed. Please try again later.",
            ).apply {
                title = "Registration email unavailable"
                type = URI.create("urn:problem:registration-email-unavailable")
            }
    }

    /**
     * Describes what is wrong with the body using only the names of the
     * fields, never their values (the body contains a password).
     */
    private fun describeUnreadableBody(exception: HttpMessageNotReadableException): String {
        val causes = generateSequence<Throwable>(exception) { it.cause }

        if (causes.any { it is StreamReadException }) {
            return "The request body is not valid JSON."
        }

        val mismatch =
            causes
                .filterIsInstance<MismatchedInputException>()
                .firstOrNull()
        val field =
            mismatch
                ?.path
                ?.mapNotNull { it.propertyName }
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString(".")

        return if (field != null) {
            "Missing or invalid field: $field."
        } else {
            "The request body could not be read."
        }
    }

    private fun invalidRegistrationRequest(detail: String): ProblemDetail =
        ProblemDetail
            .forStatusAndDetail(HttpStatus.BAD_REQUEST, detail)
            .apply {
                type = URI.create(INVALID_REGISTRATION_REQUEST)
                title = "Invalid registration request"
            }

    companion object {
        private val logger = LoggerFactory.getLogger(RegistrationRequestExceptionHandler::class.java)

        const val INVALID_REGISTRATION_REQUEST =
            "urn:problem:invalid-registration-request"
    }
}
