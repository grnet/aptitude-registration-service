package com.example.wrpregistration.domain.registration

class InvalidApplicationStateTransition(
    val from: ApplicationState,
    val to: ApplicationState
) : RuntimeException (
    "Application cannot transition from $from to $to",
)