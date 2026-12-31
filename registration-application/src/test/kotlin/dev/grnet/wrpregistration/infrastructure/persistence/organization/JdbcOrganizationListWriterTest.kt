package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.assertEquals

@Testcontainers
@SpringBootTest
class JdbcOrganizationListWriterTest
    @Autowired
    constructor(
        private val writer: JdbcOrganizationListWriter,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")
        }

        @Test
        fun `writes listed Organizations with their domains`() {
            writer.write(
                listOf(
                    OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr")),
                    OrganizationImportRow("org-itb", "ITB", listOf("aegean.gr", "itb.example")),
                ),
            )

            assertEquals(
                listOf(
                    "aegean.gr|org-itb|ITB|true",
                    "grnet.gr|org-grnet|GRNET|true",
                    "itb.example|org-itb|ITB|true",
                ),
                domainOwners(),
            )
        }

        @Test
        fun `writing the same list again adds nothing`() {
            val rows = listOf(OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr")))

            writer.write(rows)
            writer.write(rows)

            assertEquals(1, count("SELECT count(*) FROM organizations"))
            assertEquals(1, count("SELECT count(*) FROM organization_domains"))
        }

        @Test
        fun `a changed name is updated and a domain moves to its new Organization`() {
            writer.write(listOf(OrganizationImportRow("org-old", "Old", listOf("grnet.gr"))))
            jdbcTemplate.update("UPDATE organizations SET listed = false")

            writer.write(
                listOf(
                    OrganizationImportRow("org-old", "Old renamed", listOf("old.example")),
                    OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr")),
                ),
            )

            assertEquals(
                listOf("grnet.gr|org-grnet|GRNET|true", "old.example|org-old|Old renamed|true"),
                domainOwners(),
            )
        }

        @Test
        fun `details edited by Users stay when the list is written again`() {
            val rows = listOf(OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr")))
            writer.write(rows)
            jdbcTemplate.update(
                """
                UPDATE organizations
                SET legal_name = 'GRNET S.A.', street = '7, Kifisias Av.', country = 'EL', website = 'https://grnet.gr/'
                """.trimIndent(),
            )

            writer.write(rows)

            assertEquals(
                "GRNET|GRNET S.A.|7, Kifisias Av.|EL|https://grnet.gr/",
                jdbcTemplate.queryForObject(
                    "SELECT name || '|' || legal_name || '|' || street || '|' || country || '|' || website FROM organizations",
                    String::class.java,
                ),
            )
        }

        @Test
        fun `empty domain input does not remove previously assigned domains`() {
            writer.write(listOf(OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr"))))
            writer.write(listOf(OrganizationImportRow("org-grnet", "GRNET", emptyList())))
            assertEquals(listOf("grnet.gr|org-grnet|GRNET|true"), domainOwners())
        }

        private fun domainOwners(): List<String> =
            jdbcTemplate
                .queryForList(
                    """
                    SELECT d.domain || '|' || o.organization_id || '|' || o.name || '|' || o.listed
                    FROM organization_domains d JOIN organizations o ON o.id = d.organization
                    ORDER BY d.domain
                    """.trimIndent(),
                    String::class.java,
                ).filterNotNull()

        private fun count(sql: String): Int = jdbcTemplate.queryForObject(sql, Int::class.java)!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
