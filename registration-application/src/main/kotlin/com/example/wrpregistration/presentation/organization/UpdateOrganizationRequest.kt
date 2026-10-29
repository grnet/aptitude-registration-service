package com.example.wrpregistration.presentation.organization

import com.example.wrpregistration.application.organization.AddressUpdate
import com.example.wrpregistration.application.organization.FieldUpdate
import com.example.wrpregistration.application.organization.UpdateOrganizationCommand
import java.util.UUID
import tools.jackson.databind.node.ObjectNode

internal fun ObjectNode.toUpdateOrganizationCommand(
    representativeKeycloakId: UUID,
): UpdateOrganizationCommand {
    if (isEmpty) {
        throw InvalidOrganizationPatch(
            "Patch must contain at least one field",
        )
    }

    return UpdateOrganizationCommand(
        representativeKeycloakId = representativeKeycloakId,
        orgId = nonEmptyStringUpdate("id"),
        name = nonEmptyStringUpdate("name"),
        legalName = stringUpdate("legalName"),
        address = addressUpdate("address"),
        website = stringUpdate("website"),
        contactEmail = stringUpdate("contactEmail"),
    )
}


private fun ObjectNode.stringUpdate(
    fieldName: String
): FieldUpdate<String> {
    val value = get(fieldName) ?: return FieldUpdate.Unchanged

    if (value.isNull)
        return FieldUpdate.Clear

    if (!value.isString){
        throw InvalidOrganizationPatch(
            "Field '$fieldName' must be a string or null",
        )
    }

    return FieldUpdate.Set(value = value.stringValue())
}


private fun ObjectNode.addressUpdate(
    addressField: String
): FieldUpdate<AddressUpdate> {
    val value = get(addressField) ?: return FieldUpdate.Unchanged

    if (value.isNull) {
        return FieldUpdate.Clear
    }

    if (!value.isObject){
        throw InvalidOrganizationPatch(
            "Field '$addressField' must be an AddressUpdate object or null",
        )
    }

    val address = value as ObjectNode

    return FieldUpdate.Set(
        AddressUpdate(
            street = address.stringUpdate("street"),
            city = address.stringUpdate("city"),
            postalCode = address.stringUpdate("postalCode"),
            country = address.stringUpdate("country"),
        )
    )
}

private fun ObjectNode.nonEmptyStringUpdate(
    fieldName: String,
): FieldUpdate<String> {
    val update = stringUpdate(fieldName)

    if (
        update is FieldUpdate.Set &&
        update.value.isEmpty()
    ) {
        throw InvalidOrganizationPatch(
            "Field '$fieldName' must not be empty",
        )
    }

    return update
}


class InvalidOrganizationPatch(
    val reason: String,
) : RuntimeException(reason)
