package dev.grnet.wrpregistration.application.code

import java.time.Instant
import java.util.UUID

enum class ValidationCodeKind {
    REGISTRATION,
    EMAIL_CHANGE,
    INVITATION,
}

data class PendingValidationCode(
    val id: UUID,
    val kind: ValidationCodeKind,
    val representativeInternalId: UUID,
    val newEmail: String?,
    val organizationInternalId: UUID?,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    init {
        require(expiresAt.isAfter(createdAt)) {
            "Validation code must expire after its creation"
        }

        when (kind) {
            ValidationCodeKind.REGISTRATION -> {
                require(newEmail == null) {
                    "Registration code must not contain a new email"
                }
                require(organizationInternalId == null) {
                    "Registration code must not contain an organization"
                }
            }

            ValidationCodeKind.EMAIL_CHANGE -> {
                require(!newEmail.isNullOrBlank()) {
                    "Email-change code must contain a new email"
                }
                require(organizationInternalId == null) {
                    "Email-change code must not contain an organization"
                }
            }

            ValidationCodeKind.INVITATION -> {
                require(newEmail == null) {
                    "Invitation code must not contain a new email"
                }
                require(organizationInternalId != null) {
                    "Invitation code must contain an organization"
                }
            }
        }
    }
}

data class NewRegistrationValidationCode(
    val id: UUID,
    val representativeInternalId: UUID,
    val codeHashHex: String,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    init {
        require(SHA256_HEX.matches(codeHashHex)) {
            "Registration code hash must be lowercase SHA-256 hexadecimal"
        }
        require(expiresAt.isAfter(createdAt)) {
            "Registration code must expire after its creation"
        }
    }

    private companion object {
        val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    }
}

data class NewEmailChangeValidationCode(
    val id: UUID,
    val representativeInternalId: UUID,
    val newEmail: String,
    val codeHashHex: String,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    init {
        require(newEmail.isNotBlank()) {
            "Email-change code must contain a new email"
        }
        require(SHA256_HEX.matches(codeHashHex)) {
            "Email-change code hash must be lowercase SHA-256 hexadecimal"
        }
        require(expiresAt.isAfter(createdAt)) {
            "Email-change code must expire after its creation"
        }
    }

    private companion object {
        val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    }
}

data class NewInvitationValidationCode(
    val id: UUID,
    val representativeInternalId: UUID,
    val organizationInternalId: UUID,
    val invitedByRepresentativeInternalId: UUID,
    val codeHashHex: String,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    init {
        require(SHA256_HEX.matches(codeHashHex)) {
            "Invitation code hash must be lowercase SHA-256 hexadecimal"
        }
        require(expiresAt.isAfter(createdAt)) {
            "Invitation code must expire after its creation"
        }
    }

    private companion object {
        val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    }
}

data class PendingEmailChange(
    val email: String,
) {
    init {
        require(email.isNotBlank()) {
            "Pending email must not be blank"
        }
    }
}

interface ValidationCodeRepository {

    /**
     * Stores a new registration code. Any earlier registration code of
     * the same Representative that is still unused is superseded, so
     * that only the newest code can be validated.
     */
    fun createRegistration(
        code: NewRegistrationValidationCode,
    )

    fun replaceEmailChange(
        code: NewEmailChangeValidationCode,
    )

    fun createInvitation(
        code: NewInvitationValidationCode,
    )

    fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: Instant,
    ): PendingEmailChange?

    fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode?

    fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean
}
