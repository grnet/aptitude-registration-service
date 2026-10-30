package com.example.wrpregistration.application.registration


import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.domain.registration.ApplicationStateChange
import com.example.wrpregistration.domain.registration.ApplicationTransition
import com.example.wrpregistration.domain.registration.ApplicationTransitionActor
import com.example.wrpregistration.domain.registration.InvalidApplicationStateTransition
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.domain.representatives.Representative
import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
import java.time.Clock
import java.util.UUID
import org.springframework.transaction.annotation.Transactional

data class WithdrawRegistrationApplicationCommand(
    val representativeKeycloakId: UUID,
    val applicationId: UUID,
)

data class ListRegistrationApplicationsQuery(
    val representativeKeycloakId: UUID,
    val state: ApplicationState? = null,
    val intent: ApplicationIntent? = null,
    val limit: Int = 50,
    val offset: Int = 0,
)

data class GetRegistrationApplicationQuery(
    val representativeKeycloakId: UUID,
    val applicationId: UUID,
)

data class RegistrationApplicationDetails(
    val application: RegistrationApplication,
    val history: List<ApplicationTransition>,
)

@Transactional
class RegistrationApplicationService (
    private val applicationRepository: RegistrationApplicationRepository,
    private val applicationQueryRepository: RegistrationApplicationQueryRepository,
    private val representativeRepository: RepresentativeRepository,
    private val clock : Clock = Clock.systemUTC(),
){
    fun withdraw(
        command: WithdrawRegistrationApplicationCommand
    ): RegistrationApplication {
        val representative = findRepresentative(command.representativeKeycloakId)

        val organizationInternalId = organizationInternalId(representative)

        val application = findApplication(
            applicationId = command.applicationId,
            organizationInternalId = organizationInternalId,
        )

        val applicationChange = withdrawApplication(application, representative)

        if (!applicationRepository.applyStateChange(applicationChange)){
            throw RegistrationApplicationNotPending(applicationId = application.id)
        }

        return applicationChange.application
    }

    @Transactional(readOnly = true)
    fun list(
        query: ListRegistrationApplicationsQuery,
    ): RegistrationApplicationPage {
        val representative = findRepresentative(
            query.representativeKeycloakId,
        )
        val organizationInternalId =
            organizationInternalId(representative)

        return applicationQueryRepository.findAll(
            RegistrationApplicationQuery(
                organizationInternalId = organizationInternalId,
                state = query.state,
                intent = query.intent,
                limit = query.limit,
                offset = query.offset,
            ),
        )
    }

    @Transactional(readOnly = true)
    fun get(
        query: GetRegistrationApplicationQuery,
    ): RegistrationApplicationDetails {
        val representative = findRepresentative(
            query.representativeKeycloakId,
        )
        val organizationInternalId =
            organizationInternalId(representative)

        val application = findApplication(
            applicationId = query.applicationId,
            organizationInternalId = organizationInternalId,
        )

        val history =
            applicationQueryRepository.findApplicationHistory(
                applicationId = application.id,
                organizationInternalId = organizationInternalId,
            )

        return RegistrationApplicationDetails(
            application = application,
            history = history,
        )
    }

    private fun findRepresentative(
        keycloakId: UUID,
        ): Representative =
        representativeRepository.findByKeycloakId(keycloakId)?: throw ApplicationAccessDenied(keycloakId)

    private fun withdrawApplication(
        application: RegistrationApplication,
        representative: Representative,
    ): ApplicationStateChange =
        try {
            application.withdraw(
                withdrawnAt = clock.instant(),
                actor = ApplicationTransitionActor.Representative(internalId = representative.internalID),
                )
        }
        catch (
            exception: InvalidApplicationStateTransition
        ){
            throw RegistrationApplicationNotPending(applicationId = application.id, cause = exception)
        }

    private fun organizationInternalId(
        representative: Representative,
    ): UUID =
        representative.orgInternalId
            ?: throw ApplicationAccessDenied(
                representative.keycloakID,
            )

    private fun findApplication(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication =
        applicationRepository.findByIdForOrganization(
            applicationId = applicationId,
            organizationInternalId = organizationInternalId,
        ) ?: throw RegistrationApplicationNotFound(
            applicationId = applicationId,
        )
}

class ApplicationAccessDenied(
    val representativeKeycloakId: UUID,
) : RuntimeException(
    "Representative cannot access registration applications",
)

class RegistrationApplicationNotFound(
    val applicationId: UUID,
) : RuntimeException(
    "Registration application $applicationId was not found",
)

class RegistrationApplicationNotPending(
    val applicationId: UUID,
    cause: Throwable? = null,
) : RuntimeException(
    "Registration application $applicationId is not pending",
    cause,
)
