package dev.grnet.wrpregistration.domain.registration

enum class ApplicationState {
    PENDING,
    ACCEPTED,
    REJECTED,
    WITHDRAWN,
    ;

    fun transitionTo(target: ApplicationState): ApplicationState {
        if (this != PENDING || target !in finalStates) {
            throw InvalidApplicationStateTransition(
                from = this,
                to = target,
            )
        }

        return target
    }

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
