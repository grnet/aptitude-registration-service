package com.example.wrpregistration.application.registration

import com.example.wrpregistration.domain.registration.ApplicationStateChange
import com.example.wrpregistration.domain.registration.RegistrationApplication
import java.util.UUID

interface RegistrationApplicationRepository {
    fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication?

    fun applyStateChange(
        change: ApplicationStateChange
    ): Boolean
}