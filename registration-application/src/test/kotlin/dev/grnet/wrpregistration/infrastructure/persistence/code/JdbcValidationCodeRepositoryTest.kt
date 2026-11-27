package dev.grnet.wrpregistration.infrastructure.persistence.code

import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeKind
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcValidationCodeRepositoryTest
    @Autowired
    constructor(
        private val repository: ValidationCodeRepository,
        private val jdbcTemplate: JdbcTemplate,
        private val transactionTemplate: TransactionTemplate,
    ) {
        private val createdAt =
            OffsetDateTime.of(
                2026,
                11,
                1,
                10,
                0,
                0,
                0,
                ZoneOffset.UTC,
            )
        private val validatedAt = createdAt.plusHours(1)

        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.execute(
                """
                TRUNCATE TABLE codes, representatives, organization_domains, organizations
                RESTART IDENTITY CASCADE
                """.trimIndent(),
            )
        }

        @Test
        fun `creates a registration code with its exact persistence metadata`() {
            val fixture = insertFixture()
            val codeId = UUID.randomUUID()
            val hashHex = "ab".repeat(32)
            val expiresAt = createdAt.plusDays(2)

            transactionTemplate.executeWithoutResult {
                repository.createRegistration(
                    NewRegistrationValidationCode(
                        id = codeId,
                        representativeInternalId = fixture.representativeId,
                        codeHashHex = hashHex,
                        createdAt = createdAt.toInstant(),
                        expiresAt = expiresAt.toInstant(),
                    ),
                )
            }

            val stored =
                jdbcTemplate.queryForMap(
                    """
                    SELECT
                        id,
                        kind::text AS kind,
                        encode(code_hash, 'hex') AS code_hash_hex,
                        representative,
                        new_email::text AS new_email,
                        organization,
                        created_by_type::text AS created_by_type,
                        created_by,
                        created_at,
                        expires_at,
                        used_at,
                        superseded_at
                    FROM codes
                    WHERE id = ?
                    """.trimIndent(),
                    codeId,
                )

            assertEquals(codeId, stored["id"])
            assertEquals("registration", stored["kind"])
            assertEquals(hashHex, stored["code_hash_hex"])
            assertEquals(fixture.representativeId, stored["representative"])
            assertNull(stored["new_email"])
            assertNull(stored["organization"])
            assertEquals("anonymous", stored["created_by_type"])
            assertNull(stored["created_by"])
            assertEquals(
                createdAt,
                jdbcTemplate.queryForObject(
                    "SELECT created_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    codeId,
                ),
            )
            assertEquals(
                expiresAt,
                jdbcTemplate.queryForObject(
                    "SELECT expires_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    codeId,
                ),
            )
            assertNull(stored["used_at"])
            assertNull(stored["superseded_at"])
        }

        @Test
        fun `new registration code supersedes only the earlier unused registration code`() {
            val fixture = insertFixture()
            val otherFixture =
                fixture.copy(
                    representativeId = insertRepresentative(email = "other@example.com"),
                )
            val previousCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "31".repeat(32),
                )
            val usedCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "32".repeat(32),
                    usedAt = createdAt.plusMinutes(5),
                )
            val emailChangeCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "33".repeat(32),
                    newEmail = "changed@example.com",
                )
            val otherRepresentativeCodeId =
                insertCode(
                    fixture = otherFixture,
                    kind = "registration",
                    hashHex = "34".repeat(32),
                )
            val replacementCodeId = UUID.randomUUID()
            val replacementCreatedAt = createdAt.plusHours(2)

            transactionTemplate.executeWithoutResult {
                repository.createRegistration(
                    NewRegistrationValidationCode(
                        id = replacementCodeId,
                        representativeInternalId = fixture.representativeId,
                        codeHashHex = "35".repeat(32),
                        createdAt = replacementCreatedAt.toInstant(),
                        expiresAt = replacementCreatedAt.plusDays(2).toInstant(),
                    ),
                )
            }

            fun supersededAt(codeId: UUID): OffsetDateTime? =
                jdbcTemplate.queryForObject(
                    "SELECT superseded_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    codeId,
                )

            assertEquals(replacementCreatedAt, supersededAt(previousCodeId))
            assertNull(supersededAt(usedCodeId))
            assertNull(supersededAt(emailChangeCodeId))
            assertNull(supersededAt(otherRepresentativeCodeId))
            assertNull(supersededAt(replacementCodeId))

            val validation = replacementCreatedAt.plusMinutes(1).toInstant()
            transactionTemplate.executeWithoutResult {
                assertNull(
                    repository.findValidForUpdate("31".repeat(32), validation),
                )
                assertEquals(
                    replacementCodeId,
                    repository.findValidForUpdate("35".repeat(32), validation)?.id,
                )
            }
        }

        @Test
        fun `finds and maps every valid code kind`() {
            val fixture = insertFixture()
            val registrationId =
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "01".repeat(32),
                )
            val emailChangeId =
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "02".repeat(32),
                    newEmail = "new@example.com",
                )
            val invitationId =
                insertCode(
                    fixture = fixture,
                    kind = "invitation",
                    hashHex = "03".repeat(32),
                    organizationId = fixture.organizationId,
                )

            transactionTemplate.executeWithoutResult {
                val registration =
                    assertNotNull(
                        repository.findValidForUpdate(
                            "01".repeat(32),
                            validatedAt.toInstant(),
                        ),
                    )
                val emailChange =
                    assertNotNull(
                        repository.findValidForUpdate(
                            "02".repeat(32),
                            validatedAt.toInstant(),
                        ),
                    )
                val invitation =
                    assertNotNull(
                        repository.findValidForUpdate(
                            "03".repeat(32),
                            validatedAt.toInstant(),
                        ),
                    )

                assertEquals(registrationId, registration.id)
                assertEquals(ValidationCodeKind.REGISTRATION, registration.kind)
                assertEquals(fixture.representativeId, registration.representativeInternalId)
                assertNull(registration.newEmail)
                assertNull(registration.organizationInternalId)
                assertEquals(createdAt.toInstant(), registration.createdAt)
                assertEquals(createdAt.plusDays(2).toInstant(), registration.expiresAt)

                assertEquals(emailChangeId, emailChange.id)
                assertEquals(ValidationCodeKind.EMAIL_CHANGE, emailChange.kind)
                assertEquals("new@example.com", emailChange.newEmail)
                assertNull(emailChange.organizationInternalId)

                assertEquals(invitationId, invitation.id)
                assertEquals(ValidationCodeKind.INVITATION, invitation.kind)
                assertNull(invitation.newEmail)
                assertEquals(fixture.organizationId, invitation.organizationInternalId)
            }
        }

        @Test
        fun `finds only the active pending email change for its representative`() {
            val fixture = insertFixture()
            insertCode(
                fixture = fixture,
                kind = "email_change",
                hashHex = "10".repeat(32),
                newEmail = "pending@example.com",
            )
            val usedRepresentativeId =
                insertRepresentative(
                    email = "used@example.com",
                )
            insertCode(
                fixture =
                    fixture.copy(
                        representativeId = usedRepresentativeId,
                    ),
                kind = "email_change",
                hashHex = "11".repeat(32),
                newEmail = "used@example.com",
                usedAt = createdAt.plusMinutes(30),
            )
            val supersededRepresentativeId =
                insertRepresentative(
                    email = "superseded@example.com",
                )
            insertCode(
                fixture =
                    fixture.copy(
                        representativeId = supersededRepresentativeId,
                    ),
                kind = "email_change",
                hashHex = "12".repeat(32),
                newEmail = "superseded@example.com",
                supersededAt = createdAt.plusMinutes(30),
            )
            val expiredRepresentativeId =
                insertRepresentative(
                    email = "expired@example.com",
                )
            insertCode(
                fixture =
                    fixture.copy(
                        representativeId = expiredRepresentativeId,
                    ),
                kind = "email_change",
                hashHex = "13".repeat(32),
                newEmail = "expired@example.com",
                expiresAt = createdAt.plusMinutes(30),
            )

            val pending =
                repository.findPendingEmailChange(
                    representativeInternalId = fixture.representativeId,
                    queriedAt = validatedAt.toInstant(),
                )

            assertEquals("pending@example.com", pending?.email)
            assertNull(
                repository.findPendingEmailChange(
                    representativeInternalId = usedRepresentativeId,
                    queriedAt = validatedAt.toInstant(),
                ),
            )
            assertNull(
                repository.findPendingEmailChange(
                    representativeInternalId = supersededRepresentativeId,
                    queriedAt = validatedAt.toInstant(),
                ),
            )
            assertNull(
                repository.findPendingEmailChange(
                    representativeInternalId = expiredRepresentativeId,
                    queriedAt = validatedAt.toInstant(),
                ),
            )
        }

        @Test
        fun `replaces a representative pending email change atomically`() {
            val fixture = insertFixture()
            val previousCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "21".repeat(32),
                    newEmail = "previous@example.com",
                )
            val replacementCodeId = UUID.randomUUID()
            val replacementCreatedAt = createdAt.plusHours(2)

            transactionTemplate.executeWithoutResult {
                repository.replaceEmailChange(
                    NewEmailChangeValidationCode(
                        id = replacementCodeId,
                        representativeInternalId = fixture.representativeId,
                        newEmail = "replacement@example.com",
                        codeHashHex = "22".repeat(32),
                        createdAt = replacementCreatedAt.toInstant(),
                        expiresAt = replacementCreatedAt.plusDays(2).toInstant(),
                    ),
                )
            }

            assertEquals(
                replacementCreatedAt,
                jdbcTemplate.queryForObject(
                    "SELECT superseded_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    previousCodeId,
                ),
            )
            val replacement =
                jdbcTemplate.queryForMap(
                    """
                    SELECT
                        kind::text AS kind,
                        encode(code_hash, 'hex') AS code_hash_hex,
                        representative,
                        new_email::text AS new_email,
                        created_by_type::text AS created_by_type,
                        created_by,
                        superseded_at
                    FROM codes
                    WHERE id = ?
                    """.trimIndent(),
                    replacementCodeId,
                )
            assertEquals("email_change", replacement["kind"])
            assertEquals("22".repeat(32), replacement["code_hash_hex"])
            assertEquals(fixture.representativeId, replacement["representative"])
            assertEquals("replacement@example.com", replacement["new_email"])
            assertEquals("representative", replacement["created_by_type"])
            assertEquals(fixture.representativeId, replacement["created_by"])
            assertEquals(
                replacementCreatedAt,
                jdbcTemplate.queryForObject(
                    "SELECT created_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    replacementCodeId,
                ),
            )
            assertEquals(
                replacementCreatedAt.plusDays(2),
                jdbcTemplate.queryForObject(
                    "SELECT expires_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    replacementCodeId,
                ),
            )
            assertNull(replacement["superseded_at"])
        }

        @Test
        fun `does not return used superseded expired or unknown codes`() {
            val fixture = insertFixture()
            insertCode(
                fixture = fixture,
                kind = "registration",
                hashHex = "01".repeat(32),
                usedAt = createdAt.plusMinutes(30),
            )
            insertCode(
                fixture = fixture,
                kind = "registration",
                hashHex = "02".repeat(32),
                supersededAt = createdAt.plusMinutes(30),
            )
            insertCode(
                fixture = fixture,
                kind = "registration",
                hashHex = "03".repeat(32),
                expiresAt = createdAt.plusMinutes(30),
            )

            transactionTemplate.executeWithoutResult {
                assertNull(
                    repository.findValidForUpdate(
                        "01".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
                assertNull(
                    repository.findValidForUpdate(
                        "02".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
                assertNull(
                    repository.findValidForUpdate(
                        "03".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
                assertNull(
                    repository.findValidForUpdate(
                        "ff".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
            }
        }

        @Test
        fun `marks a valid code used exactly once`() {
            val fixture = insertFixture()
            val codeId =
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "01".repeat(32),
                )

            transactionTemplate.executeWithoutResult {
                assertNotNull(
                    repository.findValidForUpdate(
                        "01".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
                assertTrue(
                    repository.markUsed(
                        codeId,
                        validatedAt.toInstant(),
                    ),
                )
                assertFalse(
                    repository.markUsed(
                        codeId,
                        validatedAt.toInstant(),
                    ),
                )
            }

            val storedUsedAt =
                jdbcTemplate.queryForObject(
                    "SELECT used_at FROM codes WHERE id = ?",
                    OffsetDateTime::class.java,
                    codeId,
                )
            assertEquals(validatedAt, storedUsedAt)

            transactionTemplate.executeWithoutResult {
                assertNull(
                    repository.findValidForUpdate(
                        "01".repeat(32),
                        validatedAt.toInstant(),
                    ),
                )
            }
        }

        @Test
        fun `repository operations require an existing transaction`() {
            assertFailsWith<IllegalTransactionStateException> {
                repository.createRegistration(
                    NewRegistrationValidationCode(
                        id = UUID.randomUUID(),
                        representativeInternalId = UUID.randomUUID(),
                        codeHashHex = "ab".repeat(32),
                        createdAt = createdAt.toInstant(),
                        expiresAt = createdAt.plusDays(2).toInstant(),
                    ),
                )
            }
            assertFailsWith<IllegalTransactionStateException> {
                repository.replaceEmailChange(
                    NewEmailChangeValidationCode(
                        id = UUID.randomUUID(),
                        representativeInternalId = UUID.randomUUID(),
                        newEmail = "new@example.com",
                        codeHashHex = "ab".repeat(32),
                        createdAt = createdAt.toInstant(),
                        expiresAt = createdAt.plusDays(2).toInstant(),
                    ),
                )
            }
            assertFailsWith<IllegalTransactionStateException> {
                repository.findValidForUpdate(
                    "01".repeat(32),
                    validatedAt.toInstant(),
                )
            }
            assertFailsWith<IllegalTransactionStateException> {
                repository.markUsed(
                    UUID.randomUUID(),
                    validatedAt.toInstant(),
                )
            }
        }

        private fun insertFixture(): CodeFixture {
            val organizationId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO organizations (id, organization_id, name)
                VALUES (?, 'org-acme', 'ACME Greece')
                """.trimIndent(),
                organizationId,
            )
            val representativeId =
                insertRepresentative(
                    email = "representative@example.com",
                )
            return CodeFixture(
                representativeId = representativeId,
                organizationId = organizationId,
            )
        }

        private fun insertRepresentative(email: String): UUID {
            val representativeId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO representatives (
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name
                )
                VALUES (?, ?, ?, 'Maria', 'Example')
                """.trimIndent(),
                representativeId,
                UUID.randomUUID(),
                email,
            )
            return representativeId
        }

        private fun insertCode(
            fixture: CodeFixture,
            kind: String,
            hashHex: String,
            newEmail: String? = null,
            organizationId: UUID? = null,
            expiresAt: OffsetDateTime = createdAt.plusDays(2),
            usedAt: OffsetDateTime? = null,
            supersededAt: OffsetDateTime? = null,
        ): UUID {
            val codeId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO codes (
                    id,
                    kind,
                    code_hash,
                    representative,
                    new_email,
                    organization,
                    created_by_type,
                    created_at,
                    expires_at,
                    used_at,
                    superseded_at
                )
                VALUES (
                    ?,
                    CAST(? AS code_kind),
                    decode(?, 'hex'),
                    ?,
                    ?,
                    ?,
                    CAST('system' AS actor_type),
                    ?,
                    ?,
                    ?,
                    ?
                )
                """.trimIndent(),
                codeId,
                kind,
                hashHex,
                fixture.representativeId,
                newEmail,
                organizationId,
                createdAt,
                expiresAt,
                usedAt,
                supersededAt,
            )
            return codeId
        }

        private data class CodeFixture(
            val representativeId: UUID,
            val organizationId: UUID,
        )

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
