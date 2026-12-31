package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Testcontainers
@SpringBootTest(
    properties = [
        "wrp.organizations.source=demo",
        "wrp.organizations.demo[0].id=org-siros",
        "wrp.organizations.demo[0].name=SIROS",
        "wrp.organizations.demo[0].email-domains=",
        "wrp.trust-lists.enabled=false",
    ],
)
@ActiveProfiles("demo")
class OrganizationListStartUpTest
    @Autowired
    constructor(
        private val resolver: RegistrationOrganizationResolver,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @Test
        fun `seeded organization starts with no domain assignment`() {
            assertEquals(1, count("SELECT count(*) FROM organizations WHERE organization_id = 'org-siros' AND listed"))
            assertEquals(0, count("SELECT count(*) FROM organization_domains"))
            assertFailsWith<RegistrationOrganizationUnavailable> {
                resolver.resolve("maria@siros.org")
            }
        }

        private fun count(sql: String): Int = jdbcTemplate.queryForObject(sql, Int::class.java)!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
