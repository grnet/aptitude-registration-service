package dev.grnet.wrpregistration.infrastructure.persistence.code

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class CodeSchemaTest
    @Autowired
    constructor(
        private val jdbcTemplate: JdbcTemplate,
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
        fun `migration creates codes table and kind enum`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'codes'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )
            val enumValues =
                jdbcTemplate
                    .queryForList(
                        """
                        SELECT enum_value.enumlabel
                        FROM pg_enum enum_value
                        INNER JOIN pg_type enum_type
                            ON enum_type.oid = enum_value.enumtypid
                        WHERE enum_type.typname = 'code_kind'
                        ORDER BY enum_value.enumsortorder
                        """.trimIndent(),
                        String::class.java,
                    ).filterNotNull()

            assertEquals(true, tableExists)
            assertEquals(
                listOf("registration", "email_change", "invitation"),
                enumValues,
            )
        }

        @Test
        fun `accepts fields belonging to each code kind`() {
            val fixture = insertRepresentative()

            insertCode(
                fixture = fixture,
                kind = "registration",
                hashHex = "01".repeat(32),
            )
            insertCode(
                fixture = fixture,
                kind = "email_change",
                hashHex = "02".repeat(32),
                newEmail = "new@example.com",
            )
            insertCode(
                fixture = fixture,
                kind = "invitation",
                hashHex = "03".repeat(32),
                organizationId = fixture.organizationId,
            )

            val count =
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM codes",
                    Int::class.javaObjectType,
                )
            assertEquals(3, count)
        }

        @Test
        fun `rejects non sha256 hash and fields from another kind`() {
            val fixture = insertRepresentative()

            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "01",
                )
            }
            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "02".repeat(32),
                    newEmail = "unexpected@example.com",
                )
            }
            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "invitation",
                    hashHex = "03".repeat(32),
                    organizationId = null,
                )
            }
        }

        @Test
        fun `rejects invalid expiration and lifecycle timestamps`() {
            val fixture = insertRepresentative()

            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "01".repeat(32),
                    expiresAt = createdAt,
                )
            }
            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "02".repeat(32),
                    usedAt = createdAt.minusSeconds(1),
                )
            }
            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "registration",
                    hashHex = "03".repeat(32),
                    supersededAt = createdAt.minusSeconds(1),
                )
            }
        }

        @Test
        fun `only one pending email change exists per representative`() {
            val fixture = insertRepresentative()
            val firstCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "01".repeat(32),
                    newEmail = "first@example.com",
                )

            assertFailsWith<DataIntegrityViolationException> {
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "02".repeat(32),
                    newEmail = "second@example.com",
                )
            }

            jdbcTemplate.update(
                "UPDATE codes SET used_at = ? WHERE id = ?",
                createdAt.plusHours(1),
                firstCodeId,
            )
            val secondCodeId =
                insertCode(
                    fixture = fixture,
                    kind = "email_change",
                    hashHex = "02".repeat(32),
                    newEmail = "second@example.com",
                )
            jdbcTemplate.update(
                "UPDATE codes SET superseded_at = ? WHERE id = ?",
                createdAt.plusHours(1),
                secondCodeId,
            )
            insertCode(
                fixture = fixture,
                kind = "email_change",
                hashHex = "03".repeat(32),
                newEmail = "third@example.com",
            )

            val count =
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM codes",
                    Int::class.javaObjectType,
                )
            assertEquals(3, count)
        }

        private fun insertRepresentative(): CodeFixture {
            val organizationId = UUID.randomUUID()
            val representativeId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO organizations (id, organization_id, name)
                VALUES (?, 'org-acme', 'ACME Greece')
                """.trimIndent(),
                organizationId,
            )
            jdbcTemplate.update(
                """
                INSERT INTO representatives (
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name
                )
                VALUES (?, ?, 'representative@example.com', 'Maria', 'Example')
                """.trimIndent(),
                representativeId,
                UUID.randomUUID(),
            )
            return CodeFixture(
                representativeId = representativeId,
                organizationId = organizationId,
            )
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
            val postgres =
                PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
