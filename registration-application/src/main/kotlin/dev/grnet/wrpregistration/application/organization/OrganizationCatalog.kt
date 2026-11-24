package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.OrganizationListing
import java.time.Instant
import java.util.UUID

interface OrganizationCatalog {
    fun find(id: UUID): OrganizationListing?

    fun findListedByDomain(domain: String): OrganizationListing?

    fun lockAllDomains(): List<OrganizationListing>

    fun clearDomains(ids: List<UUID>)

    fun save(
        listing: OrganizationListing,
        at: Instant,
    )
}
