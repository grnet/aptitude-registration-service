package dev.grnet.wrpregistration.domain.registration

import java.time.Instant
import java.util.UUID

data class RegistrationApplication(
    val id: UUID,
    val organizationInternalId: UUID,
    val intent: ApplicationIntent,
    val state: ApplicationState,
    val wrpId: String,
    val submittedByInternalId: UUID,
    val submittedByName: String,
    val rejectionReason: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    init {
        require(wrpId.isNotEmpty()) {
            "WRP ID must not be empty"
        }
        require(submittedByName.isNotEmpty()) {
            "Submitted-by name must not be empty"
        }
        require(!updatedAt.isBefore(createdAt)) {
            "Updated time cannot be before creation time"
        }
        require(
            (state == ApplicationState.REJECTED) ==
                (rejectionReason != null),
        ) {
            "Rejection reason must exist only for rejected applications"
        }
    }

    /** Creates the state change that withdraws this pending application. */
    fun withdraw(
        withdrawnAt: Instant,
        actor: ApplicationTransitionActor,
    ): ApplicationStateChange = decide(ApplicationState.WITHDRAWN, withdrawnAt, actor, "Withdrawal")

    /** Creates the state change that accepts this pending application. */
    fun accept(
        acceptedAt: Instant,
        actor: ApplicationTransitionActor.Registrar,
    ): ApplicationStateChange = decide(ApplicationState.ACCEPTED, acceptedAt, actor, "Acceptance")

    private fun decide(
        target: ApplicationState,
        decidedAt: Instant,
        actor: ApplicationTransitionActor,
        decision: String,
    ): ApplicationStateChange {
        val targetState = state.transitionTo(target)

        require(!decidedAt.isBefore(updatedAt)) {
            "$decision time cannot be before the last update"
        }

        return ApplicationStateChange(
            application = copy(state = targetState, updatedAt = decidedAt),
            transition =
                ApplicationTransition(
                    from = state,
                    to = targetState,
                    at = decidedAt,
                    actor = actor,
                ),
        )
    }

    companion object {
        fun create(
            id: UUID,
            organizationInternalId: UUID,
            intent: ApplicationIntent,
            wrpId: String,
            submittedByInternalId: UUID,
            submittedByName: String,
            createdAt: Instant,
        ): ApplicationStateChange {
            val application =
                RegistrationApplication(
                    id = id,
                    organizationInternalId = organizationInternalId,
                    intent = intent,
                    state = ApplicationState.PENDING,
                    wrpId = wrpId,
                    submittedByInternalId = submittedByInternalId,
                    submittedByName = submittedByName,
                    rejectionReason = null,
                    createdAt = createdAt,
                    updatedAt = createdAt,
                )

            val transition =
                ApplicationTransition(
                    from = null,
                    to = ApplicationState.PENDING,
                    at = createdAt,
                    actor = ApplicationTransitionActor.Representative(internalId = submittedByInternalId),
                )

            return ApplicationStateChange(
                application = application,
                transition = transition,
            )
        }
    }
}

sealed interface ApplicationTransitionActor {
    data class Representative(
        val internalId: UUID,
    ) : ApplicationTransitionActor

    data class Registrar(
        val name: String,
    ) : ApplicationTransitionActor {
        init {
            require(name.isNotEmpty()) {
                "Registrar name must not be empty"
            }
        }
    }
}

data class ApplicationTransition(
    val from: ApplicationState?,
    val to: ApplicationState,
    val at: Instant,
    val actor: ApplicationTransitionActor,
) {
    init {
        if (from == null) {
            require(to == ApplicationState.PENDING) {
                "Initial transition must create a pending application"
            }
        } else {
            from.transitionTo(to)
        }
    }
}

data class ApplicationStateChange(
    val application: RegistrationApplication,
    val transition: ApplicationTransition,
)
