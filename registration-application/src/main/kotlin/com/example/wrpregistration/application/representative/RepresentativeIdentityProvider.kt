package com.example.wrpregistration.application.representative

import java.util.UUID

class NewRepresentativeIdentity(
    val email: String,
    val firstName: String,
    val lastName: String,
    val password: String,
) {
    init {
        require(email.isNotBlank()) {
            "Representative email must not be blank"
        }
        require(firstName.isNotBlank()) {
            "Representative first name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "Representative last name must not be blank"
        }
        require(password.isNotBlank()) {
            "Representative password must not be blank"
        }
    }

    override fun toString(): String =
        "NewRepresentativeIdentity(" +
            "email=$email, " +
            "firstName=$firstName, " +
            "lastName=$lastName, " +
            "password=[REDACTED])"
}

interface RepresentativeIdentityProvider {

    fun createUnverifiedRepresentative(
        identity: NewRepresentativeIdentity,
    ): UUID

    fun verifyEmail(
        representativeKeycloakId: UUID,
    )

    fun changeNames(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
    )

    fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    )
}
