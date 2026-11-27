package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.Organization
import java.util.UUID

interface OrganizationRepository {
    /** Returns whether an external Organization identifier is already used. */
    fun exists(orgId: String): Boolean

    /** Loads an Organization by its database identifier. */
    fun findByInternalId(internalId: UUID): Organization?

    /** Inserts or updates an Organization aggregate. */
    fun save(organization: Organization)
}
