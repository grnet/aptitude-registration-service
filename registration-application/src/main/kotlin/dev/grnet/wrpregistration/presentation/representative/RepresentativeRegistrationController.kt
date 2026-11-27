package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.representative.RegisterRepresentativeCommand
import dev.grnet.wrpregistration.application.representative.RepresentativeRegistrationService
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class RepresentativeRegistrationRequest(
    @field:NotBlank
    @field:Email
    val email: String,
    @field:NotBlank
    val firstName: String,
    @field:NotBlank
    val lastName: String,
    @field:NotBlank
    val password: String,
) {
    /** Converts the validated HTTP request into the registration command. */
    fun toCommand(): RegisterRepresentativeCommand =
        RegisterRepresentativeCommand(
            email = email,
            firstName = firstName,
            lastName = lastName,
            password = password,
        )
}

@RestController
@RequestMapping("/api/v1/users")
class RepresentativeRegistrationController(
    private val registrationService: RepresentativeRegistrationService,
) {
    /** Accepts a public registration request and starts email verification. */
    @PostMapping(
        consumes = [MediaType.APPLICATION_JSON_VALUE],
    )
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun registerRepresentative(
        @Valid
        @RequestBody
        request: RepresentativeRegistrationRequest,
    ) {
        registrationService.register(request.toCommand())
    }
}
