package com.example.wrpregistration.application.registration

import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.domain.registration.ApplicationTransition
import java.util.UUID

data class RegistrationApplicationQuery (
    val organizationInternalId: UUID,
    val state: ApplicationState? = null,
    val intent: ApplicationIntent? = null,
    val limit: Int = 50,
    val offset: Int = 0,
){
    init {
        require(limit in 1..200) {
            "Limit must be between 1 and 200"
        }
        require(offset >= 0) {
            "Offset must not be negative"
        }
    }
}

data class RegistrationApplicationPage(
    val items: List<RegistrationApplication>,
    val total: Long,
    val limit: Int,
    val offset: Int,
)

interface RegistrationApplicationQueryRepository {
    fun findAll(
        query: RegistrationApplicationQuery,
    ): RegistrationApplicationPage

    fun findApplicationHistory(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): List<ApplicationTransition>

    fun findApplicationDataJson(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): String?
}