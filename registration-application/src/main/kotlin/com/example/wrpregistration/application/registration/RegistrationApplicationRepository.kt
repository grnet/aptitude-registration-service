package com.example.wrpregistration.application.registration

import com.example.wrpregistration.domain.registration.ApplicationStateChange
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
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

    fun create(
        newApplication: NewRegistrationApplication,
    )
    fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication?

    fun applyStateChange(
        change: ApplicationStateChange
    ): Boolean
}