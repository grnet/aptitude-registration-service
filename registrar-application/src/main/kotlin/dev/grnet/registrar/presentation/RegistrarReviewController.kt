package dev.grnet.registrar.presentation

import dev.grnet.registrar.application.RegistrarReviewService
import dev.grnet.registrar.application.ReviewFailed
import dev.grnet.registrar.application.ReviewFailure
import dev.grnet.registrar.application.ReviewResult
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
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

data class RejectRequest(
    @field:NotBlank
    @field:Size(max = 4000)
    val reason: String,
)

@RestController
@RequestMapping("/api/v1/registrar/applications")
class RegistrarReviewController(
    private val service: RegistrarReviewService,
) {
    @GetMapping("/{id}")
    fun review(
        @PathVariable id: UUID,
        @AuthenticationPrincipal jwt: Jwt,
    ): ReviewResult = service.review(id, jwt.tokenValue)

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reject(
        @PathVariable id: UUID,
        @Valid @RequestBody request: RejectRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ) {
        service.reject(id, request.reason, jwt.tokenValue)
    }

    @PostMapping("/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reject(
        @PathVariable id: UUID,
        @AuthenticationPrincipal jwt: Jwt,
    ) {
        service.accept(id, jwt.tokenValue)
    }

    @ExceptionHandler(ReviewFailed::class)
    fun failure(error: ReviewFailed): ResponseEntity<Void> =
        ResponseEntity
            .status(
                when (error.failure) {
                    ReviewFailure.INVALID_REQUEST -> HttpStatus.BAD_REQUEST
                    ReviewFailure.UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED
                    ReviewFailure.FORBIDDEN -> HttpStatus.FORBIDDEN
                    ReviewFailure.MISSING -> HttpStatus.NOT_FOUND
                    ReviewFailure.CONFLICT -> HttpStatus.CONFLICT
                    ReviewFailure.UPSTREAM_FAILURE -> HttpStatus.BAD_GATEWAY
                },
            ).build()
}
