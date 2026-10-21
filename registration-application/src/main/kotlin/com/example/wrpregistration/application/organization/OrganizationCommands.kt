package com.example.wrpregistration.application.organization

import com.example.wrpregistration.domain.organization.PostalAddress
import java.util.UUID

data class OrganizationCommands(
    val representativeKeycloakId: UUID,
    val orgId: String,
    val name: String,
    val legalName: String? = null,
    val address: PostalAddress? = null,
    val website: String? = null,
    val email: String? = null,
)
