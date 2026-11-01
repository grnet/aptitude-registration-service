package com.example.wrpregistration.application.code

import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class ValidationCodeRepositoryTest {

    private val createdAt = Instant.parse("2026-11-01T10:00:00Z")
    private val expiresAt = Instant.parse("2026-11-03T10:00:00Z")

    @Test
    fun `registration code has no kind-specific fields`() {
        val code = code(kind = ValidationCodeKind.REGISTRATION)

        assertNull(code.newEmail)
        assertNull(code.organizationInternalId)
    }

    @Test
    fun `email change code requires new email only`() {
        val code = code(
            kind = ValidationCodeKind.EMAIL_CHANGE,
            newEmail = "new@example.com",
        )

        assertEquals("new@example.com", code.newEmail)
        assertNull(code.organizationInternalId)
    }

    @Test
    fun `invitation code requires organization only`() {
        val organizationInternalId = UUID.randomUUID()
        val code = code(
            kind = ValidationCodeKind.INVITATION,
            organizationInternalId = organizationInternalId,
        )

        assertNull(code.newEmail)
        assertEquals(
            organizationInternalId,
            code.organizationInternalId,
        )
    }

    @Test
    fun `code rejects fields belonging to another kind`() {
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.REGISTRATION,
                newEmail = "unexpected@example.com",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.EMAIL_CHANGE,
                newEmail = "new@example.com",
                organizationInternalId = UUID.randomUUID(),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.INVITATION,
                newEmail = "unexpected@example.com",
                organizationInternalId = UUID.randomUUID(),
            )
        }
    }

    @Test
    fun `code rejects missing required kind field`() {
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.EMAIL_CHANGE,
                newEmail = null,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.EMAIL_CHANGE,
                newEmail = " ",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            code(
                kind = ValidationCodeKind.INVITATION,
                organizationInternalId = null,
            )
        }
    }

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

    private fun code(
        kind: ValidationCodeKind,
        newEmail: String? = null,
        organizationInternalId: UUID? = null,
        expiresAt: Instant = this.expiresAt,
    ): PendingValidationCode =
        PendingValidationCode(
            id = UUID.randomUUID(),
            kind = kind,
            representativeInternalId = UUID.randomUUID(),
            newEmail = newEmail,
            organizationInternalId = organizationInternalId,
            createdAt = createdAt,
            expiresAt = expiresAt,
        )
}
