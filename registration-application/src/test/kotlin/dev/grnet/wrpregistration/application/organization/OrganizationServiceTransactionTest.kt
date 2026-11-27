package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import dev.grnet.wrpregistration.infrastructure.persistence.representative.JdbcRepresentativeRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Import(FailingRepresentativeRepositoryConfiguration::class)
class OrganizationServiceTransactionTest
    @Autowired
    constructor(
        private val organizationService: OrganizationService,
        private val representativeRepository: JdbcRepresentativeRepository,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")
        }

        @Test
        fun `rolls back organization when representative save fails`() {
            val representative = createRepresentative()

            representativeRepository.save(representative)

            assertFailsWith<ForcedRepresentativeSaveFailure> {
                organizationService.create(
                    OrganizationCommands(
                        representativeKeycloakId = representative.keycloakID,
                        orgId = "org-rollback",
                        name = "Rollback Organization",
                    ),
                )
            }

            val organizationCount =
                jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM organizations
                    WHERE organization_id = ?
                    """.trimIndent(),
                    Long::class.javaObjectType,
                    "org-rollback",
                )

            assertEquals(0L, organizationCount)

            val persistedRepresentative =
                representativeRepository.findByKeycloakId(
                    representative.keycloakID,
                )

            assertNull(persistedRepresentative?.orgInternalId)
            assertNull(persistedRepresentative?.joinedAt)
        }

        private fun createRepresentative(): Representative {
            val createdAt = Instant.parse("2026-10-21T12:00:00Z")

            return Representative(
                internalID =
                    UUID.fromString(
                        "436a25ac-e84c-466d-9ca7-f3ad182962f8",
                    ),
                keycloakID =
                    UUID.fromString(
                        "ab14c53c-ad2c-41b0-a31a-5dc898207e08",
                    ),
                email = "rollback@example.com",
                firstName = "Maria",
                lastName = "Rollback",
                emailVerified = true,
                active = true,
                orgInternalId = null,
                joinedAt = null,
                createdAt = createdAt,
                updatedAt = createdAt,
                syncedAt = createdAt,
            )
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }

@TestConfiguration(proxyBeanMethods = false)
class FailingRepresentativeRepositoryConfiguration {
    @Bean
    @Primary
    fun failingRepresentativeRepository(delegate: JdbcRepresentativeRepository): RepresentativeRepository =
        FailingRepresentativeRepository(delegate)
}

private class FailingRepresentativeRepository(
    private val delegate: JdbcRepresentativeRepository,
) : RepresentativeRepository {
    override fun existsByEmail(email: String): Boolean = delegate.existsByEmail(email)

    override fun findByEmail(email: String): Representative? = delegate.findByEmail(email)

    override fun findByKeycloakId(keycloakId: UUID): Representative? = delegate.findByKeycloakId(keycloakId)

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> =
        delegate.findRepresentativesByOrganizationId(orgInternalId)

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? = delegate.findByInternalIdForUpdate(internalId)

    override fun save(representative: Representative): Nothing = throw ForcedRepresentativeSaveFailure()
}

private class ForcedRepresentativeSaveFailure : RuntimeException("Forced Representative save failure")
