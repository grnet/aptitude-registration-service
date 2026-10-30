package com.example.wrpregistration.presentation.registration

import com.example.wrpregistration.application.registration.RegistrationApplicationService
import com.example.wrpregistration.application.registration.WithdrawRegistrationApplicationCommand
import java.util.UUID
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/organization/applications")
class RegistrationApplicationController(
    private val registrationApplicationService: RegistrationApplicationService,
) {
    @PostMapping(
        path = ["/{applicationId}/withdraw"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun withdraw(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable applicationId: UUID,
    ): RegistrationApplicationResponse {
        val application = registrationApplicationService.withdraw(
            WithdrawRegistrationApplicationCommand(
                representativeKeycloakId = representativeKeycloakId(jwt),
                applicationId = applicationId,
            ),
        )

        return RegistrationApplicationResponse.from(application)
    }

    private fun representativeKeycloakId(
        jwt: Jwt,
    ): UUID =
        UUID.fromString(jwt.subject)
}