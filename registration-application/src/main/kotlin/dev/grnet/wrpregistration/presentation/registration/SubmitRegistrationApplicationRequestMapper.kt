package dev.grnet.wrpregistration.presentation.registration

import dev.grnet.wrpregistration.application.registration.RegistrationApplicationData
import dev.grnet.wrpregistration.application.registration.SubmitRegistrationApplicationCommand
import tools.jackson.databind.JsonNode
import java.util.UUID

fun interface RegistrationApplicationJsonCanonicalizer {
    /** Produces the deterministic JSON representation stored for an application. */
    fun canonicalize(value: JsonNode): String
}

/** Maps the polymorphic HTTP request to the corresponding application command. */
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

private fun JsonNode.toApplicationData(canonicalizer: RegistrationApplicationJsonCanonicalizer): RegistrationApplicationData {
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

    val identifiers =
        identifierArray
            .values()
            .map { identifierNode ->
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
