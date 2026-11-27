package dev.grnet.wrpregistration.infrastructure.persistence.registration

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataAccessException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class RecordVersionSchemaTest
    @Autowired
    constructor(
        private val jdbcTemplate: JdbcTemplate,
        private val transactionTemplate: TransactionTemplate,
    ) {
        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.execute(
                """
                TRUNCATE TABLE
                    record_versions,
                    registration_records,
                    application_transitions,
                    applications,
                    representatives,
                    organizations
                RESTART IDENTITY CASCADE
                """.trimIndent(),
            )
        }

        @Test
        fun `migration creates record versions and deferred current version foreign key`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'record_versions'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )
            val deferredForeignKey =
                jdbcTemplate.queryForObject(
                    """
                    SELECT condeferrable AND condeferred
                    FROM pg_constraint
                    WHERE conname =
                        'registration_records_current_version_fk'
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )

            assertEquals(true, tableExists)
            assertEquals(true, deferredForeignKey)
        }

        @Test
        fun `deferred foreign key permits record and current version cycle`() {
            val fixture = insertFixture()

            val currentVersion =
                jdbcTemplate.queryForObject(
                    """
                    SELECT current_version
                    FROM registration_records
                    WHERE id = ?
                    """.trimIndent(),
                    UUID::class.java,
                    fixture.recordId,
                )
            val data =
                jdbcTemplate.queryForObject(
                    """
                    SELECT data::text
                    FROM record_versions
                    WHERE id = ?
                    """.trimIndent(),
                    String::class.java,
                    fixture.versionId,
                )

            assertEquals(fixture.versionId, currentVersion)
            assertTrue(checkNotNull(data).contains("wrp-acme"))
        }

        @Test
        fun `record version requires object data`() {
            val identifiers = insertBaseRows()

            assertFailsWith<DataIntegrityViolationException> {
                insertVersion(
                    versionId = UUID.randomUUID(),
                    recordId = identifiers.recordId,
                    applicationId = identifiers.applicationId,
                    version = 1,
                    dataJson = "[]",
                )
            }
        }

        @Test
        fun `record version number is unique within record`() {
            val identifiers = insertBaseRows()
            insertVersion(
                versionId = UUID.randomUUID(),
                recordId = identifiers.recordId,
                applicationId = identifiers.applicationId,
                version = 1,
            )
            val secondApplicationId = UUID.randomUUID()
            insertApplication(
                applicationId = secondApplicationId,
                organizationId = identifiers.organizationId,
                representativeId = identifiers.representativeId,
            )

            assertFailsWith<DataIntegrityViolationException> {
                insertVersion(
                    versionId = UUID.randomUUID(),
                    recordId = identifiers.recordId,
                    applicationId = secondApplicationId,
                    version = 1,
                )
            }
        }

        @Test
        fun `record versions cannot be updated or deleted`() {
            val fixture = insertFixture()

            assertFailsWith<DataAccessException> {
                jdbcTemplate.update(
                    "UPDATE record_versions SET version = 2 WHERE id = ?",
                    fixture.versionId,
                )
            }
            assertFailsWith<DataAccessException> {
                jdbcTemplate.update(
                    "DELETE FROM record_versions WHERE id = ?",
                    fixture.versionId,
                )
            }

            val count =
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM record_versions WHERE id = ?",
                    Int::class.javaObjectType,
                    fixture.versionId,
                )
            assertEquals(1, count)
        }

        @Test
        fun `migration creates intended use and certificate schema`() {
            val tables =
                jdbcTemplate.queryForList(
                    """
                    SELECT table_name
                    FROM information_schema.tables
                    WHERE table_schema = 'public'
                      AND table_name IN (
                          'intended_uses',
                          'registration_certificates'
                      )
                    ORDER BY table_name
                    """.trimIndent(),
                    String::class.java,
                )
            val certificateFormats = enumValues("certificate_format")
            val certificateStatuses = enumValues("certificate_status")

            assertEquals(
                listOf("intended_uses", "registration_certificates"),
                tables,
            )
            assertEquals(listOf("jwt", "cwt", "x509"), certificateFormats)
            assertEquals(listOf("valid", "revoked"), certificateStatuses)
        }

        @Test
        fun `intended use identifier is globally unique`() {
            val fixture = insertFixture()
            insertIntendedUse(
                intendedUseId = UUID.randomUUID(),
                fixture = fixture,
                identifier = "use-payment",
            )

            assertFailsWith<DataIntegrityViolationException> {
                insertIntendedUse(
                    intendedUseId = UUID.randomUUID(),
                    fixture = fixture,
                    identifier = "use-payment",
                )
            }
        }

        @Test
        fun `intended use must reference an existing record version`() {
            val fixture = insertFixture()

            assertFailsWith<DataIntegrityViolationException> {
                insertIntendedUse(
                    intendedUseId = UUID.randomUUID(),
                    fixture =
                        fixture.copy(
                            versionId = UUID.randomUUID(),
                        ),
                    identifier = "use-payment",
                )
            }
        }

        @Test
        fun `certificates preserve valid and revoked history`() {
            val fixture = insertFixture()
            val intendedUseId = UUID.randomUUID()
            insertIntendedUse(
                intendedUseId = intendedUseId,
                fixture = fixture,
                identifier = "use-payment",
            )
            insertCertificate(
                certificateId = UUID.randomUUID(),
                intendedUseId = intendedUseId,
                hashHex = "01",
                status = "valid",
            )
            insertCertificate(
                certificateId = UUID.randomUUID(),
                intendedUseId = intendedUseId,
                hashHex = "02",
                status = "revoked",
                revokedAt =
                    OffsetDateTime.of(
                        2026,
                        10,
                        31,
                        0,
                        0,
                        0,
                        0,
                        ZoneOffset.UTC,
                    ),
                revocationRecordedAt =
                    OffsetDateTime.of(
                        2026,
                        10,
                        31,
                        1,
                        0,
                        0,
                        0,
                        ZoneOffset.UTC,
                    ),
                revocationRecordedBy = "Registry Officer",
            )

            val statuses =
                jdbcTemplate.queryForList(
                    """
                    SELECT status::text
                    FROM registration_certificates
                    WHERE intended_use = ?
                    ORDER BY issued_at
                    """.trimIndent(),
                    String::class.java,
                    intendedUseId,
                )

            assertEquals(listOf("valid", "revoked"), statuses)
        }

        @Test
        fun `certificate rejects inconsistent revoked state`() {
            val fixture = insertFixture()
            val intendedUseId = UUID.randomUUID()
            insertIntendedUse(
                intendedUseId = intendedUseId,
                fixture = fixture,
                identifier = "use-payment",
            )

            assertFailsWith<DataIntegrityViolationException> {
                insertCertificate(
                    certificateId = UUID.randomUUID(),
                    intendedUseId = intendedUseId,
                    hashHex = "01",
                    status = "revoked",
                )
            }
        }

        @Test
        fun `certificate checksum prevents duplicate recording`() {
            val fixture = insertFixture()
            val intendedUseId = UUID.randomUUID()
            insertIntendedUse(
                intendedUseId = intendedUseId,
                fixture = fixture,
                identifier = "use-payment",
            )
            insertCertificate(
                certificateId = UUID.randomUUID(),
                intendedUseId = intendedUseId,
                hashHex = "01",
                status = "valid",
            )

            assertFailsWith<DataIntegrityViolationException> {
                insertCertificate(
                    certificateId = UUID.randomUUID(),
                    intendedUseId = intendedUseId,
                    hashHex = "01",
                    status = "valid",
                )
            }
        }

        private fun insertFixture(): FixtureIdentifiers {
            val identifiers = insertBaseRows(insertRecord = false)
            val versionId = UUID.randomUUID()

            transactionTemplate.executeWithoutResult {
                insertRecord(
                    recordId = identifiers.recordId,
                    organizationId = identifiers.organizationId,
                    currentVersionId = versionId,
                )
                insertVersion(
                    versionId = versionId,
                    recordId = identifiers.recordId,
                    applicationId = identifiers.applicationId,
                    version = 1,
                )
            }

            return identifiers.copy(versionId = versionId)
        }

        private fun insertBaseRows(insertRecord: Boolean = true): FixtureIdentifiers {
            val identifiers =
                FixtureIdentifiers(
                    organizationId = UUID.randomUUID(),
                    representativeId = UUID.randomUUID(),
                    applicationId = UUID.randomUUID(),
                    recordId = UUID.randomUUID(),
                )

            jdbcTemplate.update(
                """
                INSERT INTO organizations (id, organization_id, name)
                VALUES (?, ?, ?)
                """.trimIndent(),
                identifiers.organizationId,
                "org-acme",
                "ACME Greece",
            )
            jdbcTemplate.update(
                """
                INSERT INTO representatives (
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                """.trimIndent(),
                identifiers.representativeId,
                UUID.randomUUID(),
                "representative@example.com",
                "Maria",
                "Example",
                true,
                true,
                identifiers.organizationId,
            )
            insertApplication(
                applicationId = identifiers.applicationId,
                organizationId = identifiers.organizationId,
                representativeId = identifiers.representativeId,
            )
            if (insertRecord) {
                insertRecord(
                    recordId = identifiers.recordId,
                    organizationId = identifiers.organizationId,
                    currentVersionId = null,
                )
            }

            return identifiers
        }

        private fun insertApplication(
            applicationId: UUID,
            organizationId: UUID,
            representativeId: UUID,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO applications (
                    id,
                    organization,
                    intent,
                    state,
                    wrp_id,
                    data,
                    data_sha256,
                    submitted_by,
                    submitted_by_name,
                    created_at,
                    updated_at,
                    decided_at
                )
                VALUES (
                    ?,
                    ?,
                    CAST('create' AS application_intent),
                    CAST('accepted' AS application_state),
                    'wrp-acme',
                    CAST('{"identifier":[]}' AS jsonb),
                    decode('00', 'hex'),
                    ?,
                    'Maria Example',
                    now(),
                    now(),
                    now()
                )
                """.trimIndent(),
                applicationId,
                organizationId,
                representativeId,
            )
        }

        private fun insertRecord(
            recordId: UUID,
            organizationId: UUID,
            currentVersionId: UUID?,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO registration_records (
                    id,
                    wrp_id,
                    organization,
                    current_version
                )
                VALUES (?, 'wrp-acme', ?, ?)
                """.trimIndent(),
                recordId,
                organizationId,
                currentVersionId,
            )
        }

        private fun insertVersion(
            versionId: UUID,
            recordId: UUID,
            applicationId: UUID,
            version: Int,
            dataJson: String =
                "{\"identifier\":[{\"identifier\":\"wrp-acme\"}]}",
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO record_versions (
                    id,
                    record,
                    version,
                    application,
                    organization_id,
                    data,
                    data_sha256,
                    reviewed_sha256,
                    organization_snapshot,
                    base_sha256,
                    accepted_by
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    ?,
                    'org-acme',
                    CAST(? AS jsonb),
                    decode('00', 'hex'),
                    decode('00', 'hex'),
                    CAST('{"id":"org-acme"}' AS jsonb),
                    decode('00', 'hex'),
                    'Registry Officer'
                )
                """.trimIndent(),
                versionId,
                recordId,
                version,
                applicationId,
                dataJson,
            )
        }

        private fun insertIntendedUse(
            intendedUseId: UUID,
            fixture: FixtureIdentifiers,
            identifier: String,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO intended_uses (
                    id,
                    record,
                    intended_use_identifier,
                    created_at,
                    first_version,
                    last_modified_version,
                    content_sha256
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    DATE '2026-10-30',
                    ?,
                    ?,
                    decode('00', 'hex')
                )
                """.trimIndent(),
                intendedUseId,
                fixture.recordId,
                identifier,
                checkNotNull(fixture.versionId),
                fixture.versionId,
            )
        }

        private fun insertCertificate(
            certificateId: UUID,
            intendedUseId: UUID,
            hashHex: String,
            status: String,
            revokedAt: OffsetDateTime? = null,
            revocationRecordedAt: OffsetDateTime? = null,
            revocationRecordedBy: String? = null,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO registration_certificates (
                    id,
                    intended_use,
                    certificate_identifier,
                    format,
                    value,
                    value_sha256,
                    issued_at,
                    status,
                    revoked_at,
                    recorded_by,
                    revocation_recorded_at,
                    revocation_recorded_by
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    CAST('jwt' AS certificate_format),
                    ?,
                    decode(?, 'hex'),
                    ?,
                    CAST(? AS certificate_status),
                    ?,
                    'Registry Officer',
                    ?,
                    ?
                )
                """.trimIndent(),
                certificateId,
                intendedUseId,
                "certificate-$hashHex",
                "header.payload.signature-$hashHex",
                hashHex,
                OffsetDateTime.of(
                    2026,
                    10,
                    30,
                    hashHex.toInt(),
                    0,
                    0,
                    0,
                    ZoneOffset.UTC,
                ),
                status,
                revokedAt,
                revocationRecordedAt,
                revocationRecordedBy,
            )
        }

        private fun enumValues(typeName: String): List<String> =
            jdbcTemplate
                .queryForList(
                    """
                    SELECT enum_value.enumlabel
                    FROM pg_enum enum_value
                    INNER JOIN pg_type enum_type
                        ON enum_type.oid = enum_value.enumtypid
                    WHERE enum_type.typname = ?
                    ORDER BY enum_value.enumsortorder
                    """.trimIndent(),
                    String::class.java,
                    typeName,
                ).filterNotNull()

        private data class FixtureIdentifiers(
            val organizationId: UUID,
            val representativeId: UUID,
            val applicationId: UUID,
            val recordId: UUID,
            val versionId: UUID? = null,
        )

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres =
                PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
