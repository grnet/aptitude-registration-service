@file:Suppress("ktlint:standard:no-wildcard-imports")

package dev.grnet.wrpregistration.application.organization
import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.domain.organization.OrganizationListing
import dev.grnet.wrpregistration.domain.organization.normalizeEmailDomain
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.*

data class OrganizationImportRow(
    val id: String,
    val name: String,
    val emailDomains: List<String>,
)

data class OrganizationListImport(
    val sourceVersion: String,
    val organizations: List<OrganizationImportRow>,
)

class OrganizationImportService(
    private val catalog: OrganizationCatalog,
    private val journal: EventJournal,
    private val clock: Clock,
    private val ids: () -> UUID = UUID::randomUUID,
) {
    @Transactional
    fun importFullList(
        input: OrganizationListImport,
        operator: String,
    ): Int {
        require(input.sourceVersion.isNotBlank() && input.sourceVersion.length <= 200)
        require(input.organizations.isNotEmpty()) { "An empty authoritative list requires separate review" }
        val rows =
            input.organizations.map { row ->
                require(row.id.isNotBlank() && row.name.isNotBlank())
                row.copy(emailDomains = row.emailDomains.map(::normalizeEmailDomain))
            }
        require(rows.map { it.id }.distinct().size == rows.size) { "Duplicate organization ID" }
        val actor = EventActor.Registrar(operator)
        val old = catalog.lockAllDomains()
        val previous = old.associateBy { it.organizationId }
        val next =
            rows.map { row ->
                val existing = previous[row.id]
                OrganizationListing(
                    existing?.id ?: ids(),
                    row.id,
                    row.name,
                    true,
                    existing?.emailDomains.orEmpty() + row.emailDomains,
                )
            }
        val nextDomains = next.flatMap { it.emailDomains }
        require(nextDomains.distinct().size == nextDomains.size) {
            "A domain must have exactly one owner"
        }
        val incoming = next.map { it.organizationId }.toSet()
        val removed = old.filter { it.organizationId !in incoming }.map { it.copy(listed = false, emailDomains = emptySet()) }
        val changes = (next + removed).filter { previous[it.organizationId] != it }
        catalog.clearDomains(old.map { it.id })
        val at = clock.instant()
        for (listing in next + removed) catalog.save(listing, at)
        for (listing in changes) {
            journal.record(
                AuditEvent(
                    action =
                        when {
                            !listing.listed -> "organization.unlisted"
                            previous[listing.organizationId]?.listed != true -> "organization.listed"
                            else -> "organization.updated"
                        },
                    at = at,
                    actor = actor,
                    organizationId = listing.id,
                    reason = input.sourceVersion,
                ),
            )
        }
        return changes.size
    }
}
