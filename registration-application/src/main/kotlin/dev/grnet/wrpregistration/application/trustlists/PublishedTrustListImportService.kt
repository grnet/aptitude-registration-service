package dev.grnet.wrpregistration.application.trustlists

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import org.springframework.transaction.annotation.Transactional
import java.net.URI

data class PublishedTrustListOrganization(
    val sourceKey: String,
    val name: String,
    val website: URI,
    val legalName: String = name,
    val postalAddress: PostalAddress? = null,
)

data class ResolvedTrustListEntry(
    val record: PublishedTrustListRecord,
    val organization: PublishedTrustListOrganization,
)

fun interface PublishedTrustListOrganizationResolver {
    fun resolve(record: PublishedTrustListRecord): PublishedTrustListOrganization
}

interface PublishedTrustListRepository {
    fun replace(
        snapshot: PublishedTrustListSnapshot,
        entries: List<ResolvedTrustListEntry>,
    )
}

fun interface PublishedTrustListPublisher {
    fun publish(snapshot: PublishedTrustListSnapshot)
}

@Transactional
class PublishedTrustListImportService(
    private val resolver: PublishedTrustListOrganizationResolver,
    private val repository: PublishedTrustListRepository,
    private val journal: EventJournal,
) : PublishedTrustListPublisher {
    override fun publish(snapshot: PublishedTrustListSnapshot) {
        require(snapshot.records.isNotEmpty()) { "An empty authoritative trust-list refresh requires separate review" }
        val entries =
            snapshot.records.map { record ->
                require(record.sources.isNotEmpty()) { "Missing trust-list provenance" }
                val organization = resolver.resolve(record)
                require(organization.sourceKey.isNotBlank() && organization.name.isNotBlank()) {
                    "Missing published Organization identity or name"
                }
                ResolvedTrustListEntry(record, organization)
            }
        entries.groupBy { it.organization.sourceKey }.values.forEach { group ->
            require(group.map { it.organization }.distinct().size == 1) {
                "Conflicting Organization information for the same source identity"
            }
        }
        repository.replace(snapshot, entries)
        journal.record(
            AuditEvent(
                action = "trustlist.synced",
                at = snapshot.collectedAt,
                actor = EventActor.System,
                reason = "${entries.size} entries; ${entries.map { it.organization.sourceKey }.distinct().size} Organizations",
            ),
        )
    }
}
