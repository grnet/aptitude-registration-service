package com.example.wrpregistration.application.code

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

interface ValidationCodeRepository {

    fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode?

    fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean
}
