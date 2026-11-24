package dev.grnet.wrpregistration.presentation.registration

import org.erdtman.jcs.JsonCanonicalizer
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import java.io.IOException

@Component
class JcsRegistrationApplicationJsonCanonicalizer : RegistrationApplicationJsonCanonicalizer {
    override fun canonicalize(value: JsonNode): String =
        try {
            JsonCanonicalizer(
                value.toString(),
            ).encodedString
        } catch (exception: IOException) {
            throw InvalidRegistrationApplicationRequest(
                message =
                    "Application data cannot be canonicalized",
                cause = exception,
            )
        }
}
