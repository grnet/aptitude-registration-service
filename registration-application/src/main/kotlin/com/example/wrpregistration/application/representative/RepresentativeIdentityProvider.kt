package com.example.wrpregistration.application.representative

import java.util.UUID

interface RepresentativeIdentityProvider {

    fun verifyEmail(
        representativeKeycloakId: UUID,
    )

    fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    )
}