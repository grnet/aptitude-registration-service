package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationStateChange
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import java.time.Instant
import java.util.UUID

data class NewRegistrationApplication(
    val stateChange: ApplicationStateChange,
    val targetRecordId: UUID?,
    val canonicalDataJson: String?,
) {
    init {
        val application = stateChange.application
        val transition = stateChange.transition

        require(application.state == ApplicationState.PENDING) {
            "A new application must be pending"
        }
        require(transition.from == null) {
            "A new application must have an initial transition"
        }
        require(transition.to == ApplicationState.PENDING) {
            "The initial transition must target pending"
        }
        require(transition.at == application.createdAt) {
            "The initial transition time must match application creation"
        }

        when (application.intent) {
            ApplicationIntent.CREATE -> {
                require(targetRecordId == null) {
                    "A create application must not target an existing record"
                }
                require(!canonicalDataJson.isNullOrBlank()) {
                    "A create application must contain submitted data"
                }
            }

            ApplicationIntent.EDIT -> {
                require(targetRecordId != null) {
                    "An edit application must target an existing record"
                }
                require(!canonicalDataJson.isNullOrBlank()) {
                    "An edit application must contain submitted data"
                }
            }

            ApplicationIntent.REVOKE -> {
                require(targetRecordId != null) {
                    "A revoke application must target an existing record"
                }
                require(canonicalDataJson == null) {
                    "A revoke application must not contain submitted data"
                }
            }
        }
    }
}

interface RegistrationApplicationRepository {
    /** Persists a newly submitted pending application and its initial transition. */
    fun create(newApplication: NewRegistrationApplication)

    /** Loads an application when the caller already proved Organization ownership. */
    fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication?

    /** Applies a state transition only if the expected previous state still matches. */
    fun applyStateChange(change: ApplicationStateChange): Boolean

    /** Lists the Organization's pending applications for [wrpId], oldest first. */
    fun findPendingForWrpId(
        organizationInternalId: UUID,
        wrpId: String,
    ): List<RegistrationApplication>

    /** Lists pending applications submitted at or before [submittedBefore], oldest first. */
    fun findPendingSubmittedBefore(
        submittedBefore: Instant,
        limit: Int,
    ): List<RegistrationApplication>
}
