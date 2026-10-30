package com.example.wrpregistration.presentation.registration

import java.io.IOException
import org.erdtman.jcs.JsonCanonicalizer
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode

@Component
class JcsRegistrationApplicationJsonCanonicalizer :
    RegistrationApplicationJsonCanonicalizer {

    override fun canonicalize(
        value: JsonNode,
    ): String =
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