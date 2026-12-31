package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListPublisher
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRecord
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSnapshot
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSource
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSyncer
import dev.grnet.wrpregistration.presentation.cli.TrustListAdminArguments
import dev.grnet.wrpregistration.presentation.cli.TrustListAdminCommand
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Testcontainers
@SpringBootTest(properties = ["wrp.trust-lists.enabled=false"])
class PublishedTrustListImportIntegrationTest
    @Autowired
    constructor(
        private val publisher: PublishedTrustListPublisher,
        private val admin: OrganizationAdminService,
        private val jdbc: JdbcTemplate,
        private val mapper: JsonMapper,
        private val registrationResolver: RegistrationOrganizationResolver,
    ) {
        private val key = UUID.randomUUID().toString()
        private val website = "https://org-$key.example/"
        private val otherWebsite = "https://other-$key.example/"
        private val sourceA = URI("https://source-$key.test/pid.json")
        private val sourceB = URI("https://source-$key.test/wallet.json")

        @Test
        fun `CLI sync persists all entries creates Organizations and merges provenance`() {
            val first = record("GRNET S.A.", website, "PID")
            val records =
                listOf(
                    first,
                    first.copy(sources = setOf(sourceB)),
                    record("GRNET S.A.", website, "Wallet", setOf(sourceB)),
                    record("Aricoma Digital s.r.o.", otherWebsite, "Wallet"),
                )
            val syncer = PublishedTrustListSyncer(PublishedTrustListSource { records }, Clock.systemUTC(), publisher)
            val output = mutableListOf<String>()
            TrustListAdminCommand(admin, syncer::sync, output::add)
                .execute(TrustListAdminArguments.parse(arrayOf("--sync")))
            assertEquals(3, count("published_trust_list_entries"))
            assertEquals(4, count("published_trust_list_entry_sources"))
            assertEquals("GRNET S.A.", organizationName(website))
            assertEquals("Aricoma Digital s.r.o.", organizationName(otherWebsite))
            assertEquals("GRNET S.A.", organizationColumn(website, "legal_name"))
            assertEquals("7, Kifisias Av.", organizationColumn(website, "street"))
            assertEquals("Athens", organizationColumn(website, "city"))
            assertEquals("11523", organizationColumn(website, "postal_code"))
            assertEquals("EL", organizationColumn(website, "country"))
            assertTrue(
                admin
                    .list()
                    .single { it.organizationId == organizationId(website) }
                    .domains
                    .isEmpty(),
            )
            assertTrue(output.single().contains("3 unique entries"))
        }

        @Test
        fun `repeat and name refresh preserve identity admin domains and edited details`() {
            publish(record("Old name", website, "PID"))
            val publicId = organizationId(website)
            val internalId = internalId(website)
            admin.addDomain(publicId, "$key.example", "test-admin")
            assertEquals(internalId, registrationResolver.resolve("member@$key.example"))
            jdbc.update(
                "UPDATE organizations SET legal_name = 'Admin legal name', website = 'https://edited.example/' WHERE id = ?",
                internalId,
            )
            publish(record("Old name", website, "PID"))
            publish(record("Current upstream name", website, "Wallet"))
            assertEquals(publicId, organizationId(website))
            assertEquals(internalId, internalId(website))
            val organization = admin.list().single { it.organizationId == publicId }
            assertEquals("Current upstream name", organization.name)
            assertEquals(listOf("$key.example"), organization.domains)
            assertEquals(1, count("published_trust_list_entries"))
            assertEquals(
                "Admin legal name",
                jdbc.queryForObject("SELECT legal_name FROM organizations WHERE id = ?", String::class.java, internalId),
            )
            assertEquals(
                "https://edited.example/",
                jdbc.queryForObject("SELECT website FROM organizations WHERE id = ?", String::class.java, internalId),
            )
        }

        @Test
        fun `missing Organizations are unlisted and reappear with their domain assignments`() {
            val first = record("A", website, "PID")
            val second = record("B", otherWebsite, "Wallet")
            publish(first, second)
            val publicId = organizationId(otherWebsite)
            val oldId = internalId(otherWebsite)
            admin.addDomain(publicId, "$key.example", "test-admin")
            jdbc.update(
                "INSERT INTO organizations(organization_id, name, listed) VALUES (?, 'Unrelated', true)",
                "manual-$key",
            )
            publish(first)
            assertFalse(jdbc.queryForObject("SELECT listed FROM organizations WHERE id = ?", Boolean::class.java, oldId)!!)
            assertEquals(
                "$key.example",
                jdbc.queryForObject("SELECT domain::text FROM organization_domains WHERE organization = ?", String::class.java, oldId),
            )
            assertFailsWith<RegistrationOrganizationUnavailable> { registrationResolver.resolve("member@$key.example") }
            assertTrue(admin.list().any { it.organizationId == "manual-$key" })
            publish(first, second)
            assertEquals(oldId, internalId(otherWebsite))
            assertEquals(oldId, registrationResolver.resolve("member@$key.example"))
            assertEquals(listOf("$key.example"), admin.list().single { it.organizationId == publicId }.domains)
        }

        @Test
        fun `failed database write rolls back Organization updates entries and memory snapshot`() {
            var records = listOf(record("Original", website, "PID"))
            val syncer = PublishedTrustListSyncer(PublishedTrustListSource { records }, Clock.systemUTC(), publisher)
            val previous = syncer.sync()
            val originalId = internalId(website)
            jdbc.execute(
                "ALTER TABLE published_trust_list_entries ADD CONSTRAINT reject_import_test " +
                    "CHECK (content->'TrustedEntityInformation'->'TEName'->0->>'value' <> 'Rejected Organization') NOT VALID",
            )
            records = listOf(record("Updated", website, "Wallet"), record("Rejected Organization", otherWebsite, "PID"))
            try {
                assertFailsWith<DataAccessException> { syncer.sync() }
                assertSame(previous, syncer.latestSnapshot())
                assertEquals("Original", organizationName(website))
                assertEquals(originalId, internalId(website))
                assertEquals(1, count("published_trust_list_entries"))
                assertEquals(
                    0,
                    jdbc.queryForObject(
                        "SELECT count(*) FROM published_trust_list_organizations WHERE website = ?",
                        Int::class.java,
                        otherWebsite,
                    ),
                )
            } finally {
                jdbc.execute("ALTER TABLE published_trust_list_entries DROP CONSTRAINT reject_import_test")
            }
            syncer.sync()
            assertEquals("Updated", organizationName(website))
            assertEquals(2, count("published_trust_list_entries"))
        }

        @Test
        fun `failed audit rolls back persisted trust-list refresh`() {
            publish(record("Before", website, "PID"))
            jdbc.execute(
                "ALTER TABLE audit_log ADD CONSTRAINT reject_trustlist_audit_test " +
                    "CHECK (action <> 'trustlist.synced') NOT VALID",
            )
            try {
                assertFailsWith<DataAccessException> { publish(record("After", website, "Wallet")) }
                assertEquals("Before", organizationName(website))
                assertEquals(1, count("published_trust_list_entries"))
            } finally {
                jdbc.execute("ALTER TABLE audit_log DROP CONSTRAINT reject_trustlist_audit_test")
            }
        }

        @Test
        fun `conflicts empty batches and stale refreshes do not change existing data`() {
            val original = snapshot(record("Original", website, "PID"))
            publisher.publish(original)
            assertFailsWith<IllegalArgumentException> {
                publish(record("Original", website, "PID"), record("Different name", website, "Wallet"))
            }
            assertFailsWith<IllegalArgumentException> { publisher.publish(snapshot()) }
            assertFailsWith<IllegalArgumentException> {
                publisher.publish(PublishedTrustListSnapshot(original.collectedAt.minusSeconds(1), original.records))
            }
            assertEquals("Original", organizationName(website))
            assertEquals(1, count("published_trust_list_entries"))
        }

        @Test
        fun `concurrent refreshes serialize without duplicating Organizations or entries`() {
            val snapshot = snapshot(record("Concurrent", website, "PID"))
            val executor = Executors.newFixedThreadPool(2)
            try {
                val futures = (1..2).map { executor.submit { publisher.publish(snapshot) } }
                futures.forEach { it.get(30, TimeUnit.SECONDS) }
            } finally {
                executor.shutdownNow()
            }
            assertEquals("Concurrent", organizationName(website))
            assertEquals(1, count("published_trust_list_entries"))
            assertEquals(
                1,
                jdbc.queryForObject("SELECT count(*) FROM published_trust_list_organizations WHERE website = ?", Int::class.java, website),
            )
        }

        private fun publish(vararg records: PublishedTrustListRecord) = publisher.publish(snapshot(*records))

        private fun snapshot(vararg records: PublishedTrustListRecord) = PublishedTrustListSnapshot(Instant.now(), records.toList())

        private fun record(
            name: String,
            site: String,
            service: String,
            sources: Set<URI> = setOf(sourceA),
        ): PublishedTrustListRecord =
            PublishedTrustListRecord(
                mapper.writeValueAsString(
                    mapOf(
                        "TrustedEntityInformation" to
                            mapOf(
                                "TEName" to listOf(mapOf("lang" to "en", "value" to name)),
                                "TEAddress" to
                                    mapOf(
                                        "TEElectronicAddress" to listOf(mapOf("uriValue" to site)),
                                        "TEPostalAddress" to
                                            listOf(
                                                mapOf(
                                                    "StreetAddress" to "7, Kifisias Av.",
                                                    "Locality" to "Athens",
                                                    "PostalCode" to "11523",
                                                    "Country" to "EL",
                                                ),
                                            ),
                                    ),
                            ),
                        "TrustedEntityServices" to listOf(mapOf("ServiceInformation" to mapOf("ServiceTypeIdentifier" to service))),
                    ),
                ),
                sources,
            )

        private fun count(table: String): Int = jdbc.queryForObject("SELECT count(*) FROM $table", Int::class.java)!!

        private fun internalId(site: String): UUID =
            jdbc.queryForObject(
                "SELECT organization FROM published_trust_list_organizations WHERE website = ?",
                UUID::class.java,
                site,
            )!!

        private fun organizationId(site: String): String =
            jdbc.queryForObject(
                "SELECT organization_id FROM organizations WHERE id = ?",
                String::class.java,
                internalId(site),
            )!!

        private fun organizationName(site: String): String =
            jdbc.queryForObject(
                "SELECT name FROM organizations WHERE id = ?",
                String::class.java,
                internalId(site),
            )!!

        private fun organizationColumn(
            site: String,
            column: String,
        ): String =
            jdbc.queryForObject(
                "SELECT $column FROM organizations WHERE id = ?",
                String::class.java,
                internalId(site),
            )!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
