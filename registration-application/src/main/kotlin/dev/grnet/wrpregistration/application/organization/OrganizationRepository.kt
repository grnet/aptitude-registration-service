package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.Organization
import java.util.UUID

interface OrganizationRepository {

    fun exists(
        orgId: String,
    ): Boolean

    fun findByInternalId(
        internalId: UUID
    ): Organization?

    fun save(
        organization: Organization,
    )
}
