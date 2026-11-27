package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import java.util.UUID

data class RegistrationApplicationQuery(
    val organizationInternalId: UUID,
    val state: ApplicationState? = null,
    val intent: ApplicationIntent? = null,
    val limit: Int = 50,
    val offset: Int = 0,
) {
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
    /** Lists applications for one Organization using the supplied filters and page. */
    fun findAll(query: RegistrationApplicationQuery): RegistrationApplicationPage

    /** Returns the transition history for an Organization-owned application. */
    fun findApplicationHistory(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): List<ApplicationTransition>

    /** Returns the canonical submitted JSON for an Organization-owned application. */
    fun findApplicationDataJson(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): String?
}
