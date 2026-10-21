package com.example.wrpregistration.application.organization

import com.example.wrpregistration.domain.organization.Organization

interface OrganizationRepository {

    fun exists(
        orgId: String,
    ): Boolean

    fun save(
        organization: Organization,
    )
}
