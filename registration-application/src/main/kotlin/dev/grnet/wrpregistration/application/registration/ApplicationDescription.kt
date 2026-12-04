package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication

/** What the application asks for, for emails: "register the WRP wrp-acme". */
internal fun RegistrationApplication.describeRequest(): String =
    when (intent) {
        ApplicationIntent.CREATE -> "register the WRP $wrpId"
        ApplicationIntent.EDIT -> "edit the WRP $wrpId"
        ApplicationIntent.REVOKE -> "revoke the WRP $wrpId"
    }
