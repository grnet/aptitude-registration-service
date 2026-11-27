package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.OrganizationListing
import java.time.Instant
import java.util.UUID

interface OrganizationCatalog {
    /** Finds a listed Organization by its internal identifier. */
    fun find(id: UUID): OrganizationListing?

    /** Finds the listed Organization that owns the normalized email domain. */
    fun findListedByDomain(domain: String): OrganizationListing?

    /** Locks all listed domains for an atomic Organization-list refresh. */
    fun lockAllDomains(): List<OrganizationListing>

    /** Removes domains that are no longer present in the source list. */
    fun clearDomains(ids: List<UUID>)

    /** Saves one Organization listing and its effective timestamp. */
    fun save(
        listing: OrganizationListing,
        at: Instant,
    )
}
