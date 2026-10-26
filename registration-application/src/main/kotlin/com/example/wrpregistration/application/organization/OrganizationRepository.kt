package com.example.wrpregistration.application.organization

import com.example.wrpregistration.domain.organization.Organization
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
