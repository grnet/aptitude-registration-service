package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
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
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcOrganizationRepositoryTest
    @Autowired
    constructor(
        private val repository: JdbcOrganizationRepository,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")
        }

        @Test
        fun `save persists organization`() {
            val organization = createOrganization()

            repository.save(organization)

            val persistedOrganization = findOrganization(organization.internalId)

            assertEquals(
                PersistedOrganization(
                    internalId = organization.internalId,
                    organizationId = organization.organizationId,
                    name = organization.name,
                    legalName = organization.legalName,
                    street = organization.address?.street,
                    city = organization.address?.city,
                    postalCode = organization.address?.postalCode,
                    country = organization.address?.country,
                    website = organization.website,
                    contactEmail = organization.contactEmail,
                    createdAt = organization.createdAt,
                    updatedAt = organization.updatedAt,
                ),
                persistedOrganization,
            )
        }

        @Test
        fun `save supports nullable optional fields`() {
            val organization =
                createOrganization().copy(
                    internalId =
                        UUID.fromString(
                            "3eb83c09-bf91-4131-942f-41720b126ece",
                        ),
                    organizationId = "org-without-optional-fields",
                    legalName = null,
                    address = null,
                    website = null,
                    contactEmail = null,
                )

            repository.save(organization)

            val persistedOrganization =
                findOrganization(
                    organization.internalId,
                )

            assertNull(persistedOrganization.legalName)
            assertNull(persistedOrganization.street)
            assertNull(persistedOrganization.city)
            assertNull(persistedOrganization.postalCode)
            assertNull(persistedOrganization.country)
            assertNull(persistedOrganization.website)
            assertNull(persistedOrganization.contactEmail)
        }

        @Test
        fun `exists reports whether organization ID is stored`() {
            val organization = createOrganization()

            assertFalse(repository.exists(organization.organizationId))

            repository.save(organization)

            assertTrue(repository.exists(organization.organizationId))
        }

        private fun createOrganization(): Organization {
            val createdAt = Instant.parse("2026-10-21T12:00:00Z")

            return Organization(
                internalId =
                    UUID.fromString(
                        "b3d96f9d-b7d2-46ab-a3db-d677115f2151",
                    ),
                organizationId = "org-acme",
                name = "ACME Greece",
                legalName = "ACME Greece S.A.",
                address =
                    PostalAddress(
                        street = "Example Street 10",
                        city = "Athens",
                        postalCode = "10558",
                        country = "GR",
                    ),
                website = "https://example.com",
                contactEmail = "contact@example.com",
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        }

        @Test
        fun `findByInternalId returns stored organization`() {
            val organization = createOrganization()
            repository.save(organization)

            val result =
                repository.findByInternalId(
                    organization.internalId,
                )

            assertEquals(organization, result)
        }

        @Test
        fun `findByInternalId returns null when organization does not exist`() {
            val result =
                repository.findByInternalId(
                    UUID.fromString(
                        "439b807f-6ec7-4221-af36-a58ec85fbf63",
                    ),
                )

            assertNull(result)
        }

        @Test
        fun `findEmailDomains returns the domains of the organization sorted`() {
            val organization = createOrganization()
            repository.save(organization)
            listOf("acme.gr", "acme.example").forEach { domain ->
                jdbcTemplate.update(
                    "INSERT INTO organization_domains (domain, organization) VALUES (?, ?)",
                    domain,
                    organization.internalId,
                )
            }

            assertEquals(listOf("acme.example", "acme.gr"), repository.findEmailDomains(organization.internalId))
            assertEquals(emptyList(), repository.findEmailDomains(UUID.randomUUID()))
        }

        @Test
        fun `save updates existing organization`() {
            val organization = createOrganization()
            repository.save(organization)

            val updatedAt =
                Instant.parse(
                    "2026-10-29T18:00:00Z",
                )
            val updatedOrganization =
                organization.copy(
                    organizationId = "org-acme-updated",
                    name = "ACME Greece Updated",
                    legalName = null,
                    address = null,
                    website = null,
                    contactEmail = null,
                    updatedAt = updatedAt,
                )

            repository.save(updatedOrganization)

            val result =
                repository.findByInternalId(
                    organization.internalId,
                )

            assertEquals(updatedOrganization, result)
        }

        private fun findOrganization(internalId: UUID): PersistedOrganization =
            jdbcTemplate.queryForObject(
                """
                SELECT
                    id,
                    organization_id,
                    name,
                    legal_name,
                    street,
                    city,
                    postal_code,
                    country,
                    website,
                    contact_email,
                    created_at,
                    updated_at
                FROM organizations
                WHERE id = ?
                """.trimIndent(),
                { resultSet, _ ->
                    PersistedOrganization(
                        internalId =
                            resultSet.getObject(
                                "id",
                                UUID::class.java,
                            ),
                        organizationId =
                            resultSet.getString(
                                "organization_id",
                            ),
                        name = resultSet.getString("name"),
                        legalName = resultSet.getString("legal_name"),
                        street = resultSet.getString("street"),
                        city = resultSet.getString("city"),
                        postalCode = resultSet.getString("postal_code"),
                        country = resultSet.getString("country"),
                        website = resultSet.getString("website"),
                        contactEmail =
                            resultSet.getString(
                                "contact_email",
                            ),
                        createdAt =
                            resultSet
                                .getObject(
                                    "created_at",
                                    OffsetDateTime::class.java,
                                ).toInstant(),
                        updatedAt =
                            resultSet
                                .getObject(
                                    "updated_at",
                                    OffsetDateTime::class.java,
                                ).toInstant(),
                    )
                },
                internalId,
            ) ?: error("Organization $internalId was not found")

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }

private data class PersistedOrganization(
    val internalId: UUID,
    val organizationId: String,
    val name: String,
    val legalName: String?,
    val street: String?,
    val city: String?,
    val postalCode: String?,
    val country: String?,
    val website: String?,
    val contactEmail: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
