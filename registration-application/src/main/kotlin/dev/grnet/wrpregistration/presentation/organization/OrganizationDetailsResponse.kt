package dev.grnet.wrpregistration.presentation.organization

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.organization.OrganizationDetails
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import dev.grnet.wrpregistration.domain.representatives.Representative
import java.util.UUID

/** The Organization with the details its Users edit, and its members. Unset details are left out. */
data class OrganizationDetailsResponse(
    val id: String,
    val name: String,
    val emailDomains: List<String>,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val legalName: String?,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val address: AddressResponse?,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val website: String?,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val contactEmail: String?,
    val members: List<MemberResponse>,
) {
    companion object {
        fun from(details: OrganizationDetails): OrganizationDetailsResponse =
            OrganizationDetailsResponse(
                id = details.organization.organizationId,
                name = details.organization.name,
                emailDomains = details.emailDomains,
                legalName = details.organization.legalName,
                address = details.organization.address?.let(AddressResponse::from),
                website = details.organization.website,
                contactEmail = details.organization.contactEmail,
                members = details.members.map(MemberResponse::from),
            )
    }
}

@JsonInclude(JsonInclude.Include.NON_NULL)
data class AddressResponse(
    val street: String?,
    val city: String?,
    val postalCode: String?,
    val country: String?,
) {
    companion object {
        fun from(address: PostalAddress): AddressResponse =
            AddressResponse(
                street = address.street,
                city = address.city,
                postalCode = address.postalCode,
                country = address.country,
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
