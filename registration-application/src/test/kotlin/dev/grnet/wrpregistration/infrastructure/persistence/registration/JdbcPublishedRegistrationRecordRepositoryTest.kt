package dev.grnet.wrpregistration.infrastructure.persistence.registration

import dev.grnet.wrpregistration.application.registration.PublishedRegistrationRecord
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcPublishedRegistrationRecordRepositoryTest
    @Autowired
    constructor(
        private val repository: JdbcPublishedRegistrationRecordRepository,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        private val organizationInternalId =
            UUID.fromString(
                "13b573d1-8577-4c37-b3d3-c434bd40a28d",
            )

        private val recordId =
            UUID.fromString(
                "37641dd0-83b0-4aa0-878f-9cafcb558791",
            )

        @BeforeEach
        fun prepareDatabase() {
            jdbcTemplate.update("DELETE FROM registration_records")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")

            jdbcTemplate.update(
                """
                INSERT INTO organizations (
                    id,
                    organization_id,
                    name
                )
                VALUES (?, ?, ?)
                """.trimIndent(),
                organizationInternalId,
                "org-acme",
                "ACME Greece",
            )
        }

        @Test
        fun `findByWrpId returns published record`() {
            insertRecord(
                wrpId = "wrp-acme",
                state = "published",
            )

            val result = repository.findByWrpId("wrp-acme")

            assertEquals(
                PublishedRegistrationRecord(
                    id = recordId,
                    wrpId = "wrp-acme",
                    organizationInternalId = organizationInternalId,
                ),
                result,
            )
        }

        @Test
        fun `findByWrpId ignores removed record`() {
            insertRecord(
                wrpId = "wrp-removed",
                state = "removed",
            )

            val result = repository.findByWrpId("wrp-removed")

            assertNull(result)
        }

        @Test
        fun `findByWrpId returns null for unknown WRP ID`() {
            val result = repository.findByWrpId("wrp-unknown")

            assertNull(result)
        }

        private fun insertRecord(
            wrpId: String,
            state: String,
        ) {
            val removed = state == "removed"
            val timestamp =
                Instant
                    .parse("2026-10-30T10:00:00Z")
                    .atOffset(ZoneOffset.UTC)

            jdbcTemplate.update(
                """
                INSERT INTO registration_records (
                    id,
                    wrp_id,
                    organization,
                    state,
                    published_at,
                    updated_at,
                    removed_at,
                    removed_by_registrar,
                    removal_reason
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    CAST(? AS record_state),
                    ?,
                    ?,
                    ?,
                    ?,
                    ?
                )
                """.trimIndent(),
                recordId,
                wrpId,
                organizationInternalId,
                state,
                timestamp,
                timestamp,
                if (removed) timestamp else null,
                if (removed) "Registry Officer" else null,
                if (removed) "Registration withdrawn" else null,
            )
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres =
                PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
