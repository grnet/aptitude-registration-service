package dev.grnet.wrpregistration.domain.registration

enum class ApplicationState {
    PENDING,
    ACCEPTED,
    REJECTED,
    WITHDRAWN,
    ;

    /** Validates and returns an allowed final-state transition. */
    fun transitionTo(target: ApplicationState): ApplicationState {
        if (this != PENDING || target !in finalStates) {
            throw InvalidApplicationStateTransition(
                from = this,
                to = target,
            )
        }

        return target
    }

    /** Returns whether this state cannot transition again. */
    fun isFinal(): Boolean = this in finalStates

    private companion object {
        val finalStates =
            setOf(
                ACCEPTED,
                REJECTED,
                WITHDRAWN,
            )
    }
}

enum class ApplicationIntent {
    CREATE,
    EDIT,
    REVOKE,
}
