package dev.grnet.wrpregistration.application.representative

import java.util.UUID

fun interface RegistrationOrganizationResolver {
    /** Resolves an email address to the internal ID of its listed Organization. */
    fun resolve(email: String): UUID
}

class RegistrationOrganizationUnavailable :
    RuntimeException(
        "No eligible Organization for this registration",
    )
