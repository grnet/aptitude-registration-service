package dev.grnet.wrpregistration.application.code

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.util.HexFormat

data class ValidateCodeCommand(
    val code: String,
)

/** The public ID of the Organization the User has joined. */
data class CodeValidationResult(
    val organizationId: String,
)

@Transactional
class CodeValidationService(
    private val validationCodeRepository: ValidationCodeRepository,
    private val representativeRepository: RepresentativeRepository,
    private val representativeIdentityProvider: RepresentativeIdentityProvider,
    private val organizationRepository: OrganizationRepository,
    private val organizationResolver: RegistrationOrganizationResolver,
    private val eventJournal: EventJournal,
    private val clock: Clock = Clock.systemUTC(),
) {
    /**
     * Validates and consumes a registration code.
     *
     * The Representative joins the Organization of their email domain,
     * and the other members of the Organization are notified by email.
     */
    fun validate(command: ValidateCodeCommand): CodeValidationResult {
        if (command.code.isBlank()) {
            throw InvalidValidationCode()
        }

        val validatedAt = clock.instant()
        val code =
            findValidCode(
                rawCode = command.code,
                validatedAt = validatedAt,
            )
        val representative = findRepresentative(code)

        val result =
            applyCodeAction(
                code = code,
                representative = representative,
                validatedAt = validatedAt,
            )

        check(
            validationCodeRepository.markUsed(
                codeId = code.id,
                usedAt = validatedAt,
            ),
        ) {
            "Locked validation code could not be marked as used"
        }

        return result
    }

    private fun findValidCode(
        rawCode: String,
        validatedAt: Instant,
    ): PendingValidationCode =
        validationCodeRepository.findValidForUpdate(
            codeHashHex = sha256Hex(rawCode),
            validatedAt = validatedAt,
        ) ?: throw InvalidValidationCode()

    private fun findRepresentative(code: PendingValidationCode): Representative =
        checkNotNull(
            representativeRepository.findByInternalIdForUpdate(
                code.representativeInternalId,
            ),
        ) {
            "Validation code references a missing Representative"
        }

    private fun applyCodeAction(
        code: PendingValidationCode,
        representative: Representative,
        validatedAt: Instant,
    ): CodeValidationResult =
        when (code.kind) {
            ValidationCodeKind.REGISTRATION ->
                applyRegistrationCode(
                    representative = representative,
                    validatedAt = validatedAt,
                )
        }

    private fun applyRegistrationCode(
        representative: Representative,
        validatedAt: Instant,
    ): CodeValidationResult {
        // Registrations made before membership moved to code validation
        // already have an Organization. Resolve before Keycloak is
        // changed, so that an unlisted domain changes nothing.
        val organizationInternalId =
            representative.orgInternalId
                ?: organizationResolver.resolve(representative.email)

        representativeIdentityProvider.verifyEmail(
            representativeKeycloakId = representative.keycloakID,
            accountEnabled = representative.active,
        )

        val verified = representative.verifyEmail(validatedAt)
        representativeRepository.save(
            if (verified.orgInternalId == null) {
                verified.joinOrganization(organizationInternalId, validatedAt)
            } else {
                verified
            },
        )

        val organization =
            checkNotNull(organizationRepository.findByInternalId(organizationInternalId)) {
                "Representative references missing Organization"
            }
        notifyOtherMembers(representative, organization, validatedAt)

        return CodeValidationResult(
            organizationId = organization.organizationId,
        )
    }

    private fun notifyOtherMembers(
        member: Representative,
        organization: Organization,
        joinedAt: Instant,
    ) {
        eventJournal.record(
            AuditEvent(
                action = MEMBER_JOINED,
                at = joinedAt,
                actor = EventActor.Member(member.internalID),
                organizationId = organization.internalId,
                representative = member.internalID,
            ),
            EventNotification(
                subject = "New member: ${member.firstName} ${member.lastName} joined ${organization.name}",
                body =
                    "${member.firstName} ${member.lastName} (${member.email}) " +
                        "is now a member of ${organization.name} in the WRP Register.",
                excludeRecipient = member.internalID,
            ),
        )
    }

    private fun sha256Hex(rawCode: String): String {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(
                    rawCode.toByteArray(StandardCharsets.UTF_8),
                )

        return HexFormat.of().formatHex(digest)
    }
}

private const val MEMBER_JOINED = "organization.member_joined"

class InvalidValidationCode : RuntimeException("The validation code is invalid or unavailable")
