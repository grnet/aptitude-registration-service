package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.domain.organization.Organization

/** An Organization participating in APTITUDE, as listed in the Organization list. */
data class OrganizationResponse(
    val id: String,
    val name: String,
    val emailDomains: List<String>,
) {
    companion object {
        fun from(
            organization: Organization,
            emailDomains: List<String>,
        ): OrganizationResponse =
            OrganizationResponse(
                id = organization.organizationId,
                name = organization.name,
                emailDomains = emailDomains,
            )
    }
}
