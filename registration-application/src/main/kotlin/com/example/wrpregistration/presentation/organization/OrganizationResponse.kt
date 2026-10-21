package com.example.wrpregistration.presentation.organization

import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.organization.PostalAddress

data class OrganizationResponse(
    val id: String,
    val name: String,
    val legalName: String?,
    val address: AddressResponse?,
    val website: String?,
    val contactEmail: String?,
) {

    companion object {

        fun from(
            organization: Organization,
        ): OrganizationResponse =
            OrganizationResponse(
                id = organization.organizationId,
                name = organization.name,
                legalName = organization.legalName,
                address = organization.address?.let {
                    AddressResponse.from(it)
                },
                website = organization.website,
                contactEmail = organization.contactEmail,
            )
    }
}

data class AddressResponse(
    val street: String?,
    val city: String?,
    val postalCode: String?,
    val country: String?,
) {

    companion object {

        fun from(
            address: PostalAddress,
        ): AddressResponse =
            AddressResponse(
                street = address.street,
                city = address.city,
                postalCode = address.postalCode,
                country = address.country,
            )
    }
}