package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.OrganizationDetails
import dev.grnet.wrpregistration.domain.representatives.Representative
import java.util.UUID

data class OrganizationDetailsResponse(
    val id: String,
    val name: String,
    val legalName: String?,
    val address: AddressResponse?,
    val website: String?,
    val contactEmail: String?,
    val members: List<MemberResponse>,
) {
    companion object {
        fun from(details: OrganizationDetails): OrganizationDetailsResponse {
            val organization = details.organization

            return OrganizationDetailsResponse(
                id = organization.organizationId,
                name = organization.name,
                legalName = organization.legalName,
                address =
                    organization.address?.let {
                        AddressResponse.from(it)
                    },
                website = organization.website,
                contactEmail = organization.contactEmail,
                members =
                    details.members.map {
                        MemberResponse.from(it)
                    },
            )
        }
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
