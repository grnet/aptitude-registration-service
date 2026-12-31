package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import dev.grnet.wrpregistration.application.organization.OrganizationAdminView
import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Testcontainers
@SpringBootTest(properties = ["wrp.trust-lists.enabled=false"])
class OrganizationAdminIntegrationTest
    @Autowired
    constructor(
        private val service: OrganizationAdminService,
        private val writer: JdbcOrganizationListWriter,
        private val jdbc: JdbcTemplate,
    ) {
        private val key = UUID.randomUUID().toString()
        private val orgA = "admin-a-$key"
        private val orgB = "admin-b-$key"
        private val domain = "$key.example"

        @BeforeEach
        fun seed() {
            // Unique fixtures preserve the append-only audit log between tests.
            writer.write(
                listOf(
                    OrganizationImportRow(orgA, "Alpha", emptyList()),
                    OrganizationImportRow(orgB, "Beta", emptyList()),
                ),
            )
        }

        @Test
        fun `lists organizations without users or domains`() {
            assertEquals(listOf(orgA, orgB), listings().map { it.organizationId })
            assertTrue(listings().all { it.domains.isEmpty() })
        }

        @Test
        fun `normalizes domains preserves assignments and is idempotent`() {
            assertTrue(service.addDomain(orgA, domain.uppercase(), "registrar"))
            assertTrue(service.addDomain(orgA, "second-$domain", "registrar"))
            assertFalse(service.addDomain(orgA, domain, "registrar"))
            assertEquals(listOf(domain, "second-$domain").sorted(), listings().first().domains)
            assertEquals(2, auditCount())
        }

        @Test
        fun `rejects ownership collisions and preserves the previous owner`() {
            service.addDomain(orgA, domain, "registrar")
            assertFailsWith<IllegalArgumentException> { service.addDomain(orgB, domain, "registrar") }
            assertEquals(listOf(domain), listings().first().domains)
            assertTrue(listings().last().domains.isEmpty())
            assertEquals(1, auditCount())
        }

        @Test
        fun `rejects missing organizations invalid domains and blank operators`() {
            assertFailsWith<IllegalArgumentException> { service.addDomain("missing-$key", domain, "registrar") }
            assertFailsWith<IllegalArgumentException> { service.addDomain(orgA, "bad@domain", "registrar") }
            assertFailsWith<IllegalArgumentException> { service.addDomain(orgA, domain, " ") }
            assertTrue(listings().all { it.domains.isEmpty() })
            assertEquals(0, auditCount())
        }

        @Test
        fun `unlisted organizations are not available for domain assignment`() {
            jdbc.update("UPDATE organizations SET listed = false WHERE organization_id = ?", orgB)
            assertEquals(listOf(orgA), listings().map { it.organizationId })
            assertFailsWith<IllegalArgumentException> { service.addDomain(orgB, domain, "registrar") }
            assertEquals(0, auditCount())
        }

        @Test
        fun `audit failure rolls back the new domain`() {
            // NOT VALID preserves older audit events and checks only new writes.
            jdbc.execute(
                "ALTER TABLE audit_log ADD CONSTRAINT reject_admin_domain_test " +
                    "CHECK (action <> 'organization.domain_added') NOT VALID",
            )
            try {
                assertFailsWith<DataAccessException> { service.addDomain(orgA, domain, "registrar") }
                assertTrue(listings().first().domains.isEmpty())
                assertEquals(0, auditCount())
            } finally {
                jdbc.execute("ALTER TABLE audit_log DROP CONSTRAINT reject_admin_domain_test")
            }
        }

        private fun listings(): List<OrganizationAdminView> =
            service.list().filter { it.organizationId == orgA || it.organizationId == orgB }

        private fun auditCount(): Int =
            jdbc.queryForObject(
                """
                SELECT count(*) FROM audit_log a
                JOIN organizations o ON o.id = a.organization
                WHERE o.organization_id IN (?, ?)
                """.trimIndent(),
                Int::class.java,
                orgA,
                orgB,
            )!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
