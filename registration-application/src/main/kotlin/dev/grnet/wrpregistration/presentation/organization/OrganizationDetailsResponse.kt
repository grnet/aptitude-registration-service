package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.OrganizationDetails
import dev.grnet.wrpregistration.domain.representatives.Representative
import java.util.UUID

data class OrganizationDetailsResponse(
    val id: String,
    val name: String,
    val emailDomains: List<String>,
    val members: List<MemberResponse>,
) {
    companion object {
        fun from(details: OrganizationDetails): OrganizationDetailsResponse =
            OrganizationDetailsResponse(
                id = details.organization.organizationId,
                name = details.organization.name,
                emailDomains = details.emailDomains,
                members = details.members.map(MemberResponse::from),
            )
    }
}

data class MemberResponse(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String,
    val active: Boolean,
) {
    companion object {
        fun from(representative: Representative): MemberResponse =
            MemberResponse(
                id = representative.internalID,
                firstName = representative.firstName,
                lastName = representative.lastName,
                email = representative.email,
                active = representative.active,
            )
    }
}
