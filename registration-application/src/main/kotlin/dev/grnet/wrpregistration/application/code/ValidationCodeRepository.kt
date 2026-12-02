package dev.grnet.wrpregistration.application.code

import java.time.Instant
import java.util.UUID

enum class ValidationCodeKind {
    REGISTRATION,
}

data class PendingValidationCode(
    val id: UUID,
    val kind: ValidationCodeKind,
    val representativeInternalId: UUID,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    init {
        require(expiresAt.isAfter(createdAt)) {
            "Validation code must expire after its creation"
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

interface ValidationCodeRepository {
    /**
     * Stores a new registration code. Any earlier registration code of
     * the same Representative that is still unused is superseded, so
     * that only the newest code can be validated.
     */
    fun createRegistration(code: NewRegistrationValidationCode)

    fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode?

    fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean
}
