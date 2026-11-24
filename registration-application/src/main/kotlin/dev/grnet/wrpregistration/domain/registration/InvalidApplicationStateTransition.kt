package dev.grnet.wrpregistration.domain.registration

class InvalidApplicationStateTransition(
    val from: ApplicationState,
    val to: ApplicationState,
) : RuntimeException(
        "Application cannot transition from $from to $to",
    )
