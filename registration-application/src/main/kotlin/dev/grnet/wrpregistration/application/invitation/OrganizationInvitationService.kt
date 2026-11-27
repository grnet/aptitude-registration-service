package dev.grnet.wrpregistration.application.invitation

import dev.grnet.wrpregistration.application.code.NewInvitationValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

data class InviteRepresentativeCommand(
    val inviterKeycloakId: UUID,
    val email: String,
)

@Transactional
class OrganizationInvitationService(
    private val representativeRepository: RepresentativeRepository,
    private val validationCodeGenerator: ValidationCodeGenerator,
    private val validationCodeRepository: ValidationCodeRepository,
    private val validationCodeDelivery: ValidationCodeDelivery,
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> UUID = UUID::randomUUID,
) {
    /** Sends an invitation code to a Representative for the inviter's Organization. */
    fun invite(command: InviteRepresentativeCommand) {
        val inviter =
            representativeRepository.findByKeycloakId(
                command.inviterKeycloakId,
            ) ?: throw RepresentativeNotFound(command.inviterKeycloakId)
        val organizationInternalId =
            inviter.orgInternalId
                ?: throw InviterNotInOrganization(command.inviterKeycloakId)
        val invitee =
            representativeRepository.findByEmail(command.email)
                ?: throw InvitedRepresentativeNotFound(command.email)

        if (invitee.orgInternalId != null) {
            throw InvitedRepresentativeAlreadyInOrganization(command.email)
        }

        val now = clock.instant()
        val code = validationCodeGenerator.generate()
        validationCodeRepository.createInvitation(
            NewInvitationValidationCode(
                id = idGenerator(),
                representativeInternalId = invitee.internalID,
                organizationInternalId = organizationInternalId,
                invitedByRepresentativeInternalId = inviter.internalID,
                codeHashHex = code.hashHex,
                createdAt = now,
                expiresAt = now.plus(CODE_VALIDITY_DAYS, ChronoUnit.DAYS),
            ),
        )
        validationCodeDelivery.sendInvitationCode(
            email = invitee.email,
            rawCode = code.value,
        )
    }

    private companion object {
        const val CODE_VALIDITY_DAYS = 2L
    }
}

class InviterNotInOrganization(
    inviterKeycloakId: UUID,
) : RuntimeException(
        "Representative $inviterKeycloakId does not belong to an Organization",
    )

class InvitedRepresentativeNotFound(
    val email: String,
) : RuntimeException("No Representative exists with email $email")

class InvitedRepresentativeAlreadyInOrganization(
    val email: String,
) : RuntimeException(
        "Representative with email $email already belongs to an Organization",
    )
