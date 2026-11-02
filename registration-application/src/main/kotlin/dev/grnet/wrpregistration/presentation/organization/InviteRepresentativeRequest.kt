package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.invitation.InviteRepresentativeCommand
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import java.util.UUID

data class InviteRepresentativeRequest(
    @field:Email
    @field:NotBlank
    val email: String,
) {
    fun toCommand(
        inviterKeycloakId: UUID,
    ): InviteRepresentativeCommand =
        InviteRepresentativeCommand(
            inviterKeycloakId = inviterKeycloakId,
            email = email,
        )
}
