package com.example.wrpregistration.infrastructure.persistence.representative

import com.example.wrpregistration.domain.representatives.Representative
import java.time.Instant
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
class JdbcRepresentativeRepositoryTest @Autowired constructor(
    private val repository: JdbcRepresentativeRepository,
    private val jdbcTemplate: JdbcTemplate,
) {

    @BeforeEach
    fun cleanDatabase() {
        jdbcTemplate.update("DELETE FROM representatives")
        jdbcTemplate.update("DELETE FROM organizations")
    }

    @Test
    fun `save inserts and finds representative`() {
        val representative = createRepresentative()

        repository.save(representative)

        val persistedRepresentative = repository.findByKeycloakId(
            representative.keycloakID,
        )

        assertEquals(representative, persistedRepresentative)
    }

    @Test
    fun `find returns null when representative does not exist`() {
        val result = repository.findByKeycloakId(
            UUID.fromString(
                "c89954ed-777d-4e4d-95f8-058af08de901",
            ),
        )

        assertNull(result)
    }

    @Test
    fun `save updates representative organization membership`() {
        val representative = createRepresentative()
        val organizationInternalId = UUID.fromString(
            "17eb05d0-0527-4e9e-a942-a0c9fe6ce5ec",
        )
        val joinedAt = Instant.parse("2026-10-21T13:00:00Z")

        repository.save(representative)
        insertOrganization(organizationInternalId)

        val joinedRepresentative = representative.joinOrganization(
            orgInternalId = organizationInternalId,
            joinedAt = joinedAt,
        )

        repository.save(joinedRepresentative)

        val persistedRepresentative = repository.findByKeycloakId(
            representative.keycloakID,
        )

        assertEquals(joinedRepresentative, persistedRepresentative)
    }

    private fun createRepresentative(): Representative {
        val createdAt = Instant.parse("2026-10-21T12:00:00Z")

        return Representative(
            internalID = UUID.fromString(
                "b343c231-d788-43b0-bfb0-e59c715c804f",
            ),
            keycloakID = UUID.fromString(
                "1f5e7eb8-183b-4c4a-991f-228368ec0eb1",
            ),
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            emailVerified = true,
            active = true,
            orgInternalId = null,
            joinedAt = null,
            createdAt = createdAt,
            updatedAt = createdAt,
            syncedAt = createdAt,
        )
    }

    private fun insertOrganization(
        internalId: UUID,
    ) {
        jdbcTemplate.update(
            """
            INSERT INTO organizations (
                id,
                organization_id,
                name
            )
            VALUES (?, ?, ?)
            """.trimIndent(),
            internalId,
            "org-acme",
            "ACME Greece",
        )
    }

    companion object {

        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:18.6-alpine")
    }
}