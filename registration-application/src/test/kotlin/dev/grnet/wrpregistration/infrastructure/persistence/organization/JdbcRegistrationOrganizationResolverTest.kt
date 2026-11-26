package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Runs the resolver's SQL against a real PostgreSQL database.
 *
 * The service tests replace the resolver with a fake, so only this test
 * shows that the query finds the right Organization for a domain.
 */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcRegistrationOrganizationResolverTest
    @Autowired
    constructor(
        jdbcClient: JdbcClient,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        // Created by hand: the bean exists only with the demo profile.
        private val resolver = JdbcRegistrationOrganizationResolver(jdbcClient)

        @BeforeEach
        fun prepareDatabase() {
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")

            insertOrganization(LISTED_ORGANIZATION, listed = true, domain = "grnet.gr")
            insertOrganization(UNLISTED_ORGANIZATION, listed = false, domain = "old.example")
        }

        @Test
        fun `email in the domain of a listed Organization resolves to it`() {
            assertEquals(LISTED_ORGANIZATION, resolver.resolve("maria@grnet.gr"))
        }

        @Test
        fun `domain is matched regardless of letter case`() {
            assertEquals(LISTED_ORGANIZATION, resolver.resolve("Maria@GRNET.gr"))
        }

        @Test
        fun `domain of an Organization that is not listed is rejected`() {
            assertFailsWith<RegistrationOrganizationUnavailable> {
                resolver.resolve("maria@old.example")
            }
        }

        @Test
        fun `unknown domain is rejected`() {
            assertFailsWith<RegistrationOrganizationUnavailable> {
                resolver.resolve("maria@nowhere.example")
            }
        }

        @Test
        fun `subdomain of a listed domain is rejected`() {
            assertFailsWith<RegistrationOrganizationUnavailable> {
                resolver.resolve("maria@mail.grnet.gr")
            }
        }

        private fun insertOrganization(
            id: UUID,
            listed: Boolean,
            domain: String,
        ) {
            jdbcTemplate.update(
                "INSERT INTO organizations (id, organization_id, name, listed) VALUES (?, ?, ?, ?)",
                id,
                "org-$id",
                "Organization $id",
                listed,
            )
            jdbcTemplate.update(
                "INSERT INTO organization_domains (domain, organization) VALUES (?, ?)",
                domain,
                id,
            )
        }

        companion object {
            private val LISTED_ORGANIZATION = UUID.fromString("0f6f2f6e-6b8e-4a39-9d55-6a3b1c1d0a01")
            private val UNLISTED_ORGANIZATION = UUID.fromString("0f6f2f6e-6b8e-4a39-9d55-6a3b1c1d0a02")

            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
