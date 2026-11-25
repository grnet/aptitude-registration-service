package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import kotlin.test.assertEquals

/**
 * Starts the application with the `demo` profile on an empty database and
 * checks that registration with the demo domain can be resolved.
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("demo")
class DemoOrganizationSeederTest
    @Autowired
    constructor(
        private val seeder: DemoOrganizationSeeder,
        private val resolver: RegistrationOrganizationResolver,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @Test
        fun `demo profile accepts registrations from the demo domain`() {
            val demoOrganization = demoOrganizationInternalId()

            assertEquals(demoOrganization, resolver.resolve("maria@grnet.gr"))
        }

        @Test
        fun `running the seeder again adds nothing`() {
            seeder.run(DefaultApplicationArguments())
            seeder.run(DefaultApplicationArguments())

            assertEquals(1, count("SELECT count(*) FROM organizations WHERE organization_id = 'org-grnet-demo'"))
            assertEquals(1, count("SELECT count(*) FROM organization_domains WHERE domain = 'grnet.gr'"))
        }

        private fun demoOrganizationInternalId() =
            jdbcTemplate.queryForObject(
                "SELECT id FROM organizations WHERE organization_id = ? AND listed",
                UUID::class.java,
                DemoOrganizationSeeder.DEMO_ORGANIZATION_ID,
            )

        private fun count(sql: String): Int = jdbcTemplate.queryForObject(sql, Int::class.java)!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
