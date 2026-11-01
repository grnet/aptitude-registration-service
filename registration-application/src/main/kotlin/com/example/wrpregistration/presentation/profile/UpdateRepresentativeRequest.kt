package com.example.wrpregistration.presentation.profile

import com.example.wrpregistration.application.representative.RepresentativeFieldUpdate
import com.example.wrpregistration.application.representative.UpdateRepresentativeCommand
import java.util.UUID
import tools.jackson.databind.node.ObjectNode

internal fun ObjectNode.toUpdateRepresentativeCommand(
    representativeKeycloakId: UUID,
): UpdateRepresentativeCommand {
    if (isEmpty) {
        throw InvalidRepresentativePatch(
            "Patch must contain at least one field",
        )
    }

    val allowedFields = setOf("email", "firstName", "lastName")
    propertyNames().forEach { fieldName ->
        if (fieldName !in allowedFields) {
            throw InvalidRepresentativePatch(
                "Unknown Representative field '$fieldName'",
            )
        }
    }

    return UpdateRepresentativeCommand(
        representativeKeycloakId = representativeKeycloakId,
        email = stringUpdate("email"),
        firstName = stringUpdate("firstName"),
        lastName = stringUpdate("lastName"),
    )
}

private fun ObjectNode.stringUpdate(
    fieldName: String,
): RepresentativeFieldUpdate<String> {
    val value = get(fieldName) ?: return RepresentativeFieldUpdate.Unchanged
    if (value.isNull) {
        return RepresentativeFieldUpdate.Clear
    }
    if (!value.isString) {
        throw InvalidRepresentativePatch(
            "Field '$fieldName' must be a string or null",
        )
    }
    return RepresentativeFieldUpdate.Set(value.stringValue())
}

class InvalidRepresentativePatch(
    val reason: String,
) : RuntimeException(reason)
