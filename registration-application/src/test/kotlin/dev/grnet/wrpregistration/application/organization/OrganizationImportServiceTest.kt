package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.audit.AuditEntry
import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.domain.organization.OrganizationListing
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals

class OrganizationImportServiceTest {
    @Test
    fun `empty incoming domains preserve existing admin domains`() {
        val listingId = UUID.fromString("78509626-2b05-4a18-aac7-82187564b651")
        val catalog =
            InMemoryOrganizationCatalog(
                mutableListOf(
                    OrganizationListing(
                        id = listingId,
                        organizationId = "org-acme",
                        name = "ACME",
                        listed = true,
                        emailDomains = setOf("acme.example"),
                    ),
                ),
            )
        val service =
            OrganizationImportService(
                catalog = catalog,
                journal = RecordingEventJournal(),
                clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
            )

        service.importFullList(
            OrganizationListImport(
                sourceVersion = "snapshot-1",
                organizations = listOf(OrganizationImportRow("org-acme", "ACME", emptyList())),
            ),
            operator = "test-admin",
        )

        assertEquals(setOf("acme.example"), catalog.listings.single().emailDomains)
    }

    @Test
    fun `incoming domains do not remove existing admin domains`() {
        val listingId = UUID.fromString("78509626-2b05-4a18-aac7-82187564b651")
        val catalog =
            InMemoryOrganizationCatalog(
                mutableListOf(
                    OrganizationListing(
                        id = listingId,
                        organizationId = "org-acme",
                        name = "ACME",
                        listed = true,
                        emailDomains = setOf("admin.example"),
                    ),
                ),
            )
        val service =
            OrganizationImportService(
                catalog = catalog,
                journal = RecordingEventJournal(),
                clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
            )

        service.importFullList(
            OrganizationListImport(
                sourceVersion = "snapshot-2",
                organizations = listOf(OrganizationImportRow("org-acme", "ACME", listOf("source.example"))),
            ),
            operator = "test-admin",
        )

        assertEquals(setOf("admin.example", "source.example"), catalog.listings.single().emailDomains)
    }

    @Test
    fun `new organization may be imported without domains`() {
        val catalog = InMemoryOrganizationCatalog(mutableListOf())
        val service =
            OrganizationImportService(
                catalog = catalog,
                journal = RecordingEventJournal(),
                clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
            )

        service.importFullList(
            OrganizationListImport(
                sourceVersion = "snapshot-1",
                organizations = listOf(OrganizationImportRow("org-acme", "ACME", emptyList())),
            ),
            operator = "test-admin",
        )

        assertEquals(emptySet(), catalog.listings.single().emailDomains)
    }

    private class InMemoryOrganizationCatalog(
        var listings: MutableList<OrganizationListing>,
    ) : OrganizationCatalog {
        override fun find(id: UUID): OrganizationListing? = listings.singleOrNull { it.id == id }

        override fun findListedByDomain(domain: String): OrganizationListing? =
            listings.singleOrNull { it.listed && domain in it.emailDomains }

        override fun lockAllDomains(): List<OrganizationListing> = listings.filter { it.listed }

        override fun clearDomains(ids: List<UUID>) {
            listings =
                listings.map { listing ->
                    if (listing.id in ids) listing.copy(emailDomains = emptySet()) else listing
                }.toMutableList()
        }

        override fun save(
            listing: OrganizationListing,
            at: Instant,
        ) {
            listings = (listings.filterNot { it.id == listing.id }.toMutableList() + listing).toMutableList()
        }
    }

    private class RecordingEventJournal : EventJournal {
        override fun record(
            event: AuditEvent,
            notification: EventNotification?,
        ): Long = 1L

        override fun list(
            organizationId: UUID?,
            beforeId: Long?,
            limit: Int,
        ): List<AuditEntry> = emptyList()
    }
}