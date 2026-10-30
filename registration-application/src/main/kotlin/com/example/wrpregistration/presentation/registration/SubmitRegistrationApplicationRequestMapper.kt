package com.example.wrpregistration.presentation.registration

import com.example.wrpregistration.application.registration.RegistrationApplicationData
import com.example.wrpregistration.application.registration.SubmitRegistrationApplicationCommand
import java.util.UUID
import tools.jackson.databind.JsonNode

fun interface RegistrationApplicationJsonCanonicalizer {
    fun canonicalize(
        value: JsonNode,
    ): String
}

fun SubmitRegistrationApplicationRequest.toCommand(
    representativeKeycloakId: UUID,
    canonicalizer: RegistrationApplicationJsonCanonicalizer,
): SubmitRegistrationApplicationCommand {
    if (wrpId.isBlank()) {
        throw InvalidRegistrationApplicationRequest(
            "WRP ID must not be blank",
        )
    }

    return when (this) {
        is CreateRegistrationApplicationRequest ->
            SubmitRegistrationApplicationCommand.Create(
                representativeKeycloakId =
                    representativeKeycloakId,
                wrpId = wrpId,
                data = data.toApplicationData(canonicalizer),
            )

        is EditRegistrationApplicationRequest ->
            SubmitRegistrationApplicationCommand.Edit(
                representativeKeycloakId =
                    representativeKeycloakId,
                wrpId = wrpId,
                data = data.toApplicationData(canonicalizer),
            )

        is RevokeRegistrationApplicationRequest -> {
            if (data != null) {
                throw InvalidRegistrationApplicationRequest(
                    "A revoke application must not contain data",
                )
            }

            SubmitRegistrationApplicationCommand.Revoke(
                representativeKeycloakId =
                    representativeKeycloakId,
                wrpId = wrpId,
            )
        }
    }
}

private fun JsonNode.toApplicationData(
    canonicalizer: RegistrationApplicationJsonCanonicalizer,
): RegistrationApplicationData {
    if (!isObject) {
        throw InvalidRegistrationApplicationRequest(
            "Application data must be a JSON object",
        )
    }

    val identifierArray = get("identifier")

    if (identifierArray == null || !identifierArray.isArray) {
        throw InvalidRegistrationApplicationRequest(
            "Application data must contain an identifier array",
        )
    }

    val identifiers = identifierArray.values().map { identifierNode ->
        val identifier = identifierNode.get("identifier")

        if (
            identifier == null ||
            !identifier.isString ||
            identifier.asString().isBlank()
        ) {
            throw InvalidRegistrationApplicationRequest(
                "Each identifier entry must contain a non-blank identifier",
            )
        }

        identifier.asString()
    }.toSet()

    if (identifiers.isEmpty()) {
        throw InvalidRegistrationApplicationRequest(
            "Application data must contain at least one identifier",
        )
    }

    return RegistrationApplicationData(
        canonicalJson = canonicalizer.canonicalize(this),
        identifiers = identifiers,
    )
}

class InvalidRegistrationApplicationRequest(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
