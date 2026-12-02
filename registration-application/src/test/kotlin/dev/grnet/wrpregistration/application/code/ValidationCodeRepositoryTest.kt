package dev.grnet.wrpregistration.application.code

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ValidationCodeRepositoryTest {
    private val createdAt = Instant.parse("2026-11-01T10:00:00Z")
    private val expiresAt = Instant.parse("2026-11-03T10:00:00Z")

    @Test
    fun `code must expire after creation`() {
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.REGISTRATION,
                expiresAt = createdAt,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.REGISTRATION,
                expiresAt = createdAt.minusSeconds(1),
            )
        }
    }

    @Test
    fun `new registration code accepts a lowercase SHA-256 hash`() {
        val code =
            NewRegistrationValidationCode(
                id = UUID.randomUUID(),
                representativeInternalId = UUID.randomUUID(),
                codeHashHex = "ab".repeat(32),
                createdAt = createdAt,
                expiresAt = expiresAt,
            )

        assertEquals("ab".repeat(32), code.codeHashHex)
    }

    @Test
    fun `new registration code rejects malformed hashes`() {
        listOf(
            "",
            "ab".repeat(31),
            "AB".repeat(32),
            "gg".repeat(32),
        ).forEach { malformedHash ->
            assertFailsWith<IllegalArgumentException> {
                NewRegistrationValidationCode(
                    id = UUID.randomUUID(),
                    representativeInternalId = UUID.randomUUID(),
                    codeHashHex = malformedHash,
                    createdAt = createdAt,
                    expiresAt = expiresAt,
                )
            }
        }
    }

    @Test
    fun `new registration code must expire after creation`() {
        listOf(
            createdAt,
            createdAt.minusSeconds(1),
        ).forEach { invalidExpiration ->
            assertFailsWith<IllegalArgumentException> {
                NewRegistrationValidationCode(
                    id = UUID.randomUUID(),
                    representativeInternalId = UUID.randomUUID(),
                    codeHashHex = "ab".repeat(32),
                    createdAt = createdAt,
                    expiresAt = invalidExpiration,
                )
            }
        }
    }

    private fun code(
        kind: ValidationCodeKind,
        expiresAt: Instant = this.expiresAt,
    ): PendingValidationCode =
        PendingValidationCode(
            id = UUID.randomUUID(),
            kind = kind,
            representativeInternalId = UUID.randomUUID(),
            createdAt = createdAt,
            expiresAt = expiresAt,
        )
}
