package dev.grnet.wrpregistration.presentation.registrar

import dev.grnet.wrpregistration.application.registrar.RegistrarApplicationMissing
import dev.grnet.wrpregistration.application.registrar.RegistrarDecisionConflict
import dev.grnet.wrpregistration.application.registrar.RegistrarReviewService
import dev.grnet.wrpregistration.domain.registration.InvalidApplicationStateTransition
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class RejectApplicationRequest(
    @field:NotBlank
    @field:Size(max = 4000)
    val reason: String,
)

data class ReviewResponse(
    val applicationId: UUID,
    val wrpId: String,
    val intent: String,
    val state: String,
    val submittedDataJson: String?,
    val rejectionReason: String?,
)

@RestController
@RequestMapping("/internal/registrar/applications")
@ConditionalOnProperty(name = ["wrp.registrar.enabled"], havingValue = "true")
class InternalRegistrarController(
    private val service: RegistrarReviewService,
) {
    @GetMapping("/{id}")
    fun review(
        @PathVariable id: UUID,
    ): ReviewResponse {
        val review = service.review(id)
        val application = review.application
        return ReviewResponse(
            applicationId = application.id,
            wrpId = application.wrpId,
            intent = application.intent.name.lowercase(),
            state = application.state.name.lowercase(),
            submittedDataJson = review.submittedDataJson,
            rejectionReason = application.rejectionReason,
        )
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reject(
        @PathVariable id: UUID,
        @Valid @RequestBody request: RejectApplicationRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ) {
        val subject = requireNotNull(jwt.subject)
        service.reject(id, reason = request.reason, subject = subject)
    }

    @PostMapping("/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun accept(
        @PathVariable id: UUID,
        @AuthenticationPrincipal jwt: Jwt,
    ) {
        val subject = requireNotNull(jwt.subject)
        service.accept(id, subject)
    }

    @ExceptionHandler(RegistrarApplicationMissing::class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun missing() = Unit

    @ExceptionHandler(RegistrarDecisionConflict::class, InvalidApplicationStateTransition::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun conflict() = Unit
}
