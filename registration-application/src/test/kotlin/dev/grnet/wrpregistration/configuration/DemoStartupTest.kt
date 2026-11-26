package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.profile.TrustListCatalog
import dev.grnet.wrpregistration.application.profile.TrustListEntry
import dev.grnet.wrpregistration.application.profile.TrustListKind
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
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
 * Starts the application with the `demo` profile and the trust list on an
 * empty database.
 *
 * The trust-list catalog checks at startup that its Organizations exist,
 * so this only starts if the demo Organization list (application-demo.yml)
 * is loaded before the catalog is built.
 */
@Testcontainers
@SpringBootTest(
    properties = [
        "wrp.demo.trustlist.enabled=true",
        "wrp.demo.trustlist.snapshots[0].path=src/test/resources/trustlists/demo-snapshot.json",
        "wrp.demo.trustlist.snapshots[0].source=https://trust.siros.org/demo.json",
        "wrp.demo.trustlist.snapshots[0].entries[0].name=Demo Wallet",
        "wrp.demo.trustlist.snapshots[0].entries[0].organizationId=org-siros",
        "wrp.demo.trustlist.snapshots[0].entries[0].kind=WP",
    ],
)
@ActiveProfiles("demo")
class DemoStartupTest
    @Autowired
    constructor(
        private val resolver: RegistrationOrganizationResolver,
        private val trustListCatalog: TrustListCatalog,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @Test
        fun `every demo domain resolves to its Organization`() {
            mapOf(
                "maria@grnet.gr" to "org-grnet",
                "maria@siros.org" to "org-siros",
                "maria@aegean.gr" to "org-itb",
                "maria@pagopa.it" to "org-pagopa",
            ).forEach { (email, organizationId) ->
                assertEquals(internalIdOf(organizationId), resolver.resolve(email), email)
            }
        }

        @Test
        fun `trust-list entries are bound to a demo Organization`() {
            assertEquals(
                listOf(TrustListEntry("Demo Wallet", TrustListKind.WP, "https://trust.siros.org/demo.json")),
                trustListCatalog.findByOrganizationId("org-siros"),
            )
        }

        private fun internalIdOf(organizationId: String): UUID =
            jdbcTemplate.queryForObject(
                "SELECT id FROM organizations WHERE organization_id = ?",
                UUID::class.java,
                organizationId,
            )!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
