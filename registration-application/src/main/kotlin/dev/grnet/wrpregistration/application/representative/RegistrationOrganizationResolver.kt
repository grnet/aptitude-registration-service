package dev.grnet.wrpregistration.application.representative

import java.util.*


fun interface RegistrationOrganizationResolver {
    fun resolve(email: String): UUID
}

class RegistrationOrganizationUnavailable :
    RuntimeException("No eligible Organization for this registration")