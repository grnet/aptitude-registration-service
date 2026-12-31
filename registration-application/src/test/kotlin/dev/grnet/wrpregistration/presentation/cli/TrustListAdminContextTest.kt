package dev.grnet.wrpregistration.presentation.cli

import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSnapshot
import dev.grnet.wrpregistration.configuration.PublishedTrustListWorker
import dev.grnet.wrpregistration.infrastructure.persistence.organization.JdbcOrganizationListWriter
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.ApplicationContext
import org.springframework.security.web.SecurityFilterChain
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = [
        "wrp.trust-lists.enabled=false",
        "wrp.trust-lists.polling-enabled=false",
        "wrp.auto-accept.enabled=false",
        "wrp.notification.enabled=false",
    ],
)
class TrustListAdminContextTest
    @Autowired
    constructor(
        private val context: ApplicationContext,
        private val organizations: OrganizationAdminService,
        private val writer: JdbcOrganizationListWriter,
    ) {
        @Test
        fun `non web context starts without scheduler or security filter chain`() {
            assertTrue(context.getBeansOfType(PublishedTrustListWorker::class.java).isEmpty())
            assertTrue(context.getBeansOfType(SecurityFilterChain::class.java).isEmpty())
        }

        @Test
        fun `sync command invokes shared use case callback once`() {
            var calls = 0
            val output = mutableListOf<String>()
            TrustListAdminCommand(
                organizations,
                {
                    calls++
                    PublishedTrustListSnapshot(Instant.EPOCH, emptyList())
                },
                output::add,
            ).execute(TrustListAdminArguments.parse(arrayOf("--sync")))
            assertEquals(1, calls)
            assertTrue(output.single().contains("0 unique entries"))
        }

        @Test
        fun `list command does not fetch upstream data`() {
            val output = mutableListOf<String>()
            TrustListAdminCommand(organizations, { error("List must not fetch") }, output::add)
                .execute(TrustListAdminArguments.parse(arrayOf("--list")))
            assertTrue(output.first().contains("Organization ID"))
        }

        @Test
        fun `add domain command assigns to existing organization without fetching`() {
            writer.write(listOf(OrganizationImportRow("org-cli", "CLI fixture", emptyList())))
            val output = mutableListOf<String>()
            val command = TrustListAdminCommand(organizations, { error("Add must not fetch") }, output::add)
            val args =
                TrustListAdminArguments.parse(
                    arrayOf("--add-domain", "--organization-id", "org-cli", "--domain", "CLI.EXAMPLE", "--operator", "admin"),
                )
            command.execute(args)
            command.execute(args)
            assertEquals(listOf("cli.example"), organizations.list().single { it.organizationId == "org-cli" }.domains)
            assertTrue(output.first().contains("added", ignoreCase = true))
            assertTrue(output.last().contains("already", ignoreCase = true))
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
