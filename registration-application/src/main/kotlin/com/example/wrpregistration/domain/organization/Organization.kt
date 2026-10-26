package com.example.wrpregistration.domain.organization

import java.time.Instant
import java.util.UUID

data class Organization(
    val internalId: UUID,
    val organizationId: String,
    val name: String,
    val legalName: String? = null,
    val address: PostalAddress? = null,
    val website: String? = null,
    val contactEmail: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant
) {
    init {
        require(organizationId.isNotEmpty()) { "Organization id must not be empty" }
        require(name.isNotEmpty()) { "Name must not be empty" }
    }
}


data class PostalAddress(
    val street: String? = null,
    val city: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
) {
    constructor(street: String, city: String, postalCode: String, country: String, p4: Any) : this(
        street,
        city,
        postalCode,
        country
    )

    init {
        require(country == null || COUNTRY_FORMAT.matches(country)) {
            "Country code must contain exactly two uppercase letters"
        }
    }

    private companion object {
        val COUNTRY_FORMAT = Regex("^[A-Z]{2}$")
    }
}
