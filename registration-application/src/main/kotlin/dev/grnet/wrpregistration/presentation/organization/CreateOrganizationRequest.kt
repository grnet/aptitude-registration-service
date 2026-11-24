package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.OrganizationCommands
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.hibernate.validator.constraints.URL
import java.util.UUID

data class CreateOrganizationRequest(
    @field:Size(min = 1)
    val id: String,
    @field:Size(min = 1)
    val name: String,
    val legalName: String? = null,
    @field:Valid
    val address: AddressRequest? = null,
    @field:Size(min = 1)
    @field:URL
    val website: String? = null,
    @field:Size(min = 1)
    @field:Email
    val contactEmail: String? = null,
) {
    fun toCommand(representativeKeycloakId: UUID): OrganizationCommands =
        OrganizationCommands(
            representativeKeycloakId = representativeKeycloakId,
            orgId = id,
            name = name,
            legalName = legalName,
            address = address?.toDomain(),
            website = website,
            email = contactEmail,
        )
}

data class AddressRequest(
    val street: String? = null,
    val city: String? = null,
    val postalCode: String? = null,
    @field:Pattern(regexp = "^[A-Z]{2}$")
    val country: String? = null,
) {
    fun toDomain(): PostalAddress =
        PostalAddress(
            street = street,
            city = city,
            postalCode = postalCode,
            country = country,
        )
}
