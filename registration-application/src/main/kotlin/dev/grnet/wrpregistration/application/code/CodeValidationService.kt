package dev.grnet.wrpregistration.application.code

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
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

data class CodeValidationResult(
    val kind: ValidationCodeKind,
    val organizationId: String? = null,
) {
    init {
        require(
            (kind == ValidationCodeKind.INVITATION) ==
                (organizationId != null),
        ) {
            "Only invitation validation can return an Organization ID"
        }
    }
}

@Transactional
class CodeValidationService(
    private val validationCodeRepository: ValidationCodeRepository,
    private val representativeRepository: RepresentativeRepository,
    private val representativeIdentityProvider: RepresentativeIdentityProvider,
    private val organizationRepository: OrganizationRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    /** Validates and consumes a registration, email-change, or invitation code. */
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

            ValidationCodeKind.EMAIL_CHANGE ->
                applyEmailChangeCode(
                    code = code,
                    representative = representative,
                    validatedAt = validatedAt,
                )

            ValidationCodeKind.INVITATION ->
                applyInvitationCode(
                    code = code,
                    representative = representative,
                    validatedAt = validatedAt,
                )
        }

    private fun applyRegistrationCode(
        representative: Representative,
        validatedAt: Instant,
    ): CodeValidationResult {
        representativeIdentityProvider.verifyEmail(
            representativeKeycloakId = representative.keycloakID,
            accountEnabled = representative.active,
        )

        representativeRepository.save(
            representative.verifyEmail(validatedAt),
        )

        return CodeValidationResult(
            kind = ValidationCodeKind.REGISTRATION,
        )
    }

    private fun applyEmailChangeCode(
        code: PendingValidationCode,
        representative: Representative,
        validatedAt: Instant,
    ): CodeValidationResult {
        val newEmail =
            checkNotNull(code.newEmail) {
                "Email-change code does not contain a new email"
            }

        representativeIdentityProvider.changeVerifiedEmail(
            representativeKeycloakId = representative.keycloakID,
            newEmail = newEmail,
        )

        representativeRepository.save(
            representative.changeEmail(
                newEmail = newEmail,
                changedAt = validatedAt,
            ),
        )

        return CodeValidationResult(
            kind = ValidationCodeKind.EMAIL_CHANGE,
        )
    }

    private fun applyInvitationCode(
        code: PendingValidationCode,
        representative: Representative,
        validatedAt: Instant,
    ): CodeValidationResult {
        val organizationInternalId =
            checkNotNull(code.organizationInternalId) {
                "Invitation code does not contain an Organization"
            }

        val organization =
            checkNotNull(
                organizationRepository.findByInternalId(
                    organizationInternalId,
                ),
            ) {
                "Invitation code references a missing Organization"
            }

        representativeRepository.save(
            representative.joinOrganization(
                orgInternalId = organizationInternalId,
                joinedAt = validatedAt,
            ),
        )

        return CodeValidationResult(
            kind = ValidationCodeKind.INVITATION,
            organizationId = organization.organizationId,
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

class InvalidValidationCode : RuntimeException("The validation code is invalid or unavailable")
