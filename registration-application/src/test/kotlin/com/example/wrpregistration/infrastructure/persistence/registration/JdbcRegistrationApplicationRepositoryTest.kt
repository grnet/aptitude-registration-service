package com.example.wrpregistration.infrastructure.persistence.registration

import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
import com.example.wrpregistration.domain.registration.RegistrationApplication
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer

@Testcontainers
@SpringBootTest
class JdbcRegistrationApplicationRepositoryTest @Autowired constructor(
    private val repository:
        JdbcRegistrationApplicationRepository,
    private val jdbcTemplate: JdbcTemplate,
) {

    private val organizationInternalId = UUID.fromString(
        "13b573d1-8577-4c37-b3d3-c434bd40a28d",
    )

    private val representativeInternalId = UUID.fromString(
        "461d58bc-830d-45ad-b81d-e060fb545135",
    )

    private val applicationId = UUID.fromString(
        "5f789f81-0066-43ef-b753-eb872a97f165",
    )

    private val targetRecordId = UUID.fromString(
        "37641dd0-83b0-4aa0-878f-9cafcb558791",
    )

    private val createdAt =
        Instant.parse("2026-10-30T10:00:00Z")

    private val updatedAt =
        Instant.parse("2026-10-30T11:00:00Z")

    @BeforeEach
    fun prepareDatabase() {
        jdbcTemplate.update(
            "DELETE FROM application_transitions",
        )
        jdbcTemplate.update("DELETE FROM applications")
        jdbcTemplate.update("DELETE FROM representatives")
        jdbcTemplate.update("DELETE FROM organizations")

        insertOrganization()
        insertRepresentative()
        insertApplication()
    }

    @Test
    fun `find returns application belonging to organization`() {
        val result = repository.findByIdForOrganization(
            applicationId = applicationId,
            organizationInternalId =
                organizationInternalId,
        )

        assertEquals(
            RegistrationApplication(
                id = applicationId,
                organizationInternalId =
                    organizationInternalId,
                intent = ApplicationIntent.REVOKE,
                state = ApplicationState.PENDING,
                wrpId = "wrp-acme",
                submittedByInternalId =
                    representativeInternalId,
                submittedByName = "Maria Example",
                createdAt = createdAt,
                updatedAt = updatedAt,
            ),
            result,
        )
    }

    @Test
    fun `find returns null for different organization`() {
        val differentOrganizationId = UUID.fromString(
            "07512c1c-18db-43bc-9418-25cd73ef5712",
        )

        val result = repository.findByIdForOrganization(
            applicationId = applicationId,
            organizationInternalId =
                differentOrganizationId,
        )

        assertNull(result)
    }

    private fun insertOrganization() {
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

    private fun insertRepresentative() {
        val representativeCreatedAt =
            Instant.parse("2026-10-30T08:00:00Z")
        val joinedAt =
            Instant.parse("2026-10-30T09:00:00Z")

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
                joined_at,
                created_at,
                updated_at,
                synced_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            representativeInternalId,
            UUID.fromString(
                "b86f2680-6b7c-4830-9025-0358724ab12f",
            ),
            "representative@example.com",
            "Maria",
            "Example",
            true,
            true,
            organizationInternalId,
            joinedAt.atOffset(ZoneOffset.UTC),
            representativeCreatedAt.atOffset(
                ZoneOffset.UTC,
            ),
            joinedAt.atOffset(ZoneOffset.UTC),
            joinedAt.atOffset(ZoneOffset.UTC),
        )
    }

    private fun insertApplication() {
        jdbcTemplate.update(
            """
            INSERT INTO applications (
                id,
                organization,
                intent,
                state,
                wrp_id,
                target_record,
                submitted_by,
                submitted_by_name,
                created_at,
                updated_at
            )
            VALUES (
                ?,
                ?,
                CAST(? AS application_intent),
                CAST(? AS application_state),
                ?,
                ?,
                ?,
                ?,
                ?,
                ?
            )
            """.trimIndent(),
            applicationId,
            organizationInternalId,
            "revoke",
            "pending",
            "wrp-acme",
            targetRecordId,
            representativeInternalId,
            "Maria Example",
            createdAt.atOffset(ZoneOffset.UTC),
            updatedAt.atOffset(ZoneOffset.UTC),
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
