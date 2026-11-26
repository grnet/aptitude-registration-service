package dev.grnet.wrpregistration.infrastructure.persistence.representative

import dev.grnet.wrpregistration.domain.representatives.Representative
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
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcRepresentativeRepositoryTest
    @Autowired
    constructor(
        private val repository: JdbcRepresentativeRepository,
        private val jdbcTemplate: JdbcTemplate,
        private val transactionTemplate: TransactionTemplate,
    ) {
        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")
        }

        @Test
        fun `save inserts and finds representative`() {
            val representative = createRepresentative()

            repository.save(representative)

            val persistedRepresentative =
                repository.findByKeycloakId(
                    representative.keycloakID,
                )

            assertEquals(representative, persistedRepresentative)
        }

        @Test
        fun `find returns null when representative does not exist`() {
            val result =
                repository.findByKeycloakId(
                    UUID.fromString(
                        "c89954ed-777d-4e4d-95f8-058af08de901",
                    ),
                )

            assertNull(result)
        }

        @Test
        fun `email existence lookup is case insensitive`() {
            repository.save(createRepresentative())

            assertTrue(
                repository.existsByEmail("REPRESENTATIVE@EXAMPLE.COM"),
            )
            assertTrue(
                repository.existsByEmail("representative@example.com"),
            )
            assertFalse(
                repository.existsByEmail("unknown@example.com"),
            )
        }

        @Test
        fun `finds representative by internal ID inside transaction`() {
            val representative = createRepresentative()
            repository.save(representative)

            val result =
                transactionTemplate.execute {
                    repository.findByInternalIdForUpdate(
                        representative.internalID,
                    )
                }

            assertEquals(representative, result)
        }

        @Test
        fun `locked lookup returns null for unknown internal ID`() {
            val result =
                transactionTemplate.execute {
                    repository.findByInternalIdForUpdate(UUID.randomUUID())
                }

            assertNull(result)
        }

        @Test
        fun `locked lookup requires existing transaction`() {
            assertFailsWith<IllegalTransactionStateException> {
                repository.findByInternalIdForUpdate(UUID.randomUUID())
            }
        }

        @Test
        fun `save updates representative organization membership`() {
            val representative = createRepresentative()
            val organizationInternalId =
                UUID.fromString(
                    "17eb05d0-0527-4e9e-a942-a0c9fe6ce5ec",
                )
            val joinedAt = Instant.parse("2026-10-21T13:00:00Z")

            repository.save(representative)
            insertOrganization(organizationInternalId)

            val joinedRepresentative =
                representative.joinOrganization(
                    orgInternalId = organizationInternalId,
                    joinedAt = joinedAt,
                )

            repository.save(joinedRepresentative)

            val persistedRepresentative =
                repository.findByKeycloakId(
                    representative.keycloakID,
                )

            assertEquals(joinedRepresentative, persistedRepresentative)
        }

        @Test
        fun `findRepresentativesByOrganizationId returns organization members`() {
            val organizationInternalId =
                UUID.fromString(
                    "17eb05d0-0527-4e9e-a942-a0c9fe6ce5ec",
                )
            val firstJoinedAt =
                Instant.parse(
                    "2026-10-21T13:00:00Z",
                )
            val secondJoinedAt =
                Instant.parse(
                    "2026-10-21T14:00:00Z",
                )

            insertOrganization(organizationInternalId)

            val firstRepresentative =
                createRepresentative()
                    .joinOrganization(
                        orgInternalId = organizationInternalId,
                        joinedAt = firstJoinedAt,
                    )
            val secondRepresentative =
                createRepresentative()
                    .copy(
                        internalID =
                            UUID.fromString(
                                "cfbb4ec4-df0f-4a95-9199-56ca897af305",
                            ),
                        keycloakID =
                            UUID.fromString(
                                "037dcb88-78e9-4e39-b31d-826a6ee9a93a",
                            ),
                        email = "second@example.com",
                    ).joinOrganization(
                        orgInternalId = organizationInternalId,
                        joinedAt = secondJoinedAt,
                    )

            repository.save(secondRepresentative)
            repository.save(firstRepresentative)

            val result =
                repository.findRepresentativesByOrganizationId(
                    organizationInternalId,
                )

            assertEquals(
                listOf(
                    firstRepresentative,
                    secondRepresentative,
                ),
                result,
            )
        }

        @Test
        fun `findRepresentativesByOrganizationId returns empty list when organization has no members`() {
            val organizationInternalId =
                UUID.fromString(
                    "17eb05d0-0527-4e9e-a942-a0c9fe6ce5ec",
                )
            insertOrganization(organizationInternalId)

            val result =
                repository.findRepresentativesByOrganizationId(
                    organizationInternalId,
                )

            assertEquals(
                emptyList<Representative>(),
                result,
            )
        }

        private fun createRepresentative(): Representative {
            val createdAt = Instant.parse("2026-10-21T12:00:00Z")

            return Representative(
                internalID =
                    UUID.fromString(
                        "b343c231-d788-43b0-bfb0-e59c715c804f",
                    ),
                keycloakID =
                    UUID.fromString(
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

        private fun insertOrganization(internalId: UUID) {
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
