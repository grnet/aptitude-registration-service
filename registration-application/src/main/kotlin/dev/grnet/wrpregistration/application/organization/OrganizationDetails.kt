package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative

data class OrganizationDetails(
    val organization: Organization,
    val emailDomains: List<String>,
    val members: List<Representative>,
)
