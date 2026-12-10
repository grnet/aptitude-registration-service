package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.AddressUpdate
import dev.grnet.wrpregistration.application.organization.FieldUpdate
import dev.grnet.wrpregistration.application.organization.InvalidOrganizationUpdate
import dev.grnet.wrpregistration.application.organization.UpdateOrganizationCommand
import tools.jackson.databind.node.ObjectNode
import java.util.UUID

private val EDITABLE_FIELDS = setOf("legalName", "address", "website", "contactEmail")
private val LISTED_FIELDS = setOf("id", "name", "emailDomains", "members")
private val ADDRESS_FIELDS = setOf("street", "city", "postalCode", "country")

/**
 * Reads a JSON merge patch of the Organization: a field left out stays as
 * it is, a field set to null is removed. The ID, name, email domains and
 * members cannot be edited.
 */
internal fun ObjectNode.toUpdateOrganizationCommand(representativeKeycloakId: UUID): UpdateOrganizationCommand {
    if (isEmpty) {
        throw InvalidOrganizationUpdate("The patch must contain at least one field")
    }
    checkFields(this, EDITABLE_FIELDS, prefix = "")

    return UpdateOrganizationCommand(
        representativeKeycloakId = representativeKeycloakId,
        legalName = stringUpdate("legalName"),
        address = addressUpdate("address"),
        website = stringUpdate("website"),
        contactEmail = stringUpdate("contactEmail"),
    )
}

private fun checkFields(
    node: ObjectNode,
    allowed: Set<String>,
    prefix: String,
) {
    node.propertyNames().forEach { name ->
        if (prefix.isEmpty() && name in LISTED_FIELDS) {
            throw InvalidOrganizationUpdate(
                "Field '$name' cannot be edited: it comes from the list of APTITUDE Organizations",
            )
        }
        if (name !in allowed) {
            throw InvalidOrganizationUpdate("Unknown field '$prefix$name'")
        }
    }
}

private fun ObjectNode.stringUpdate(
    fieldName: String,
    prefix: String = "",
): FieldUpdate<String> {
    val value = get(fieldName) ?: return FieldUpdate.Unchanged

    if (value.isNull) {
        return FieldUpdate.Clear
    }
    if (!value.isString) {
        throw InvalidOrganizationUpdate("Field '$prefix$fieldName' must be a string or null")
    }
    val text = value.stringValue().trim()
    if (text.isEmpty()) {
        throw InvalidOrganizationUpdate("Field '$prefix$fieldName' must not be blank; use null to remove it")
    }
    return FieldUpdate.Set(text)
}

private fun ObjectNode.addressUpdate(fieldName: String): FieldUpdate<AddressUpdate> {
    val value = get(fieldName) ?: return FieldUpdate.Unchanged

    if (value.isNull) {
        return FieldUpdate.Clear
    }
    if (value !is ObjectNode) {
        throw InvalidOrganizationUpdate("Field '$fieldName' must be an object or null")
    }
    val prefix = "$fieldName."
    checkFields(value, ADDRESS_FIELDS, prefix)

    return FieldUpdate.Set(
        AddressUpdate(
            street = value.stringUpdate("street", prefix),
            city = value.stringUpdate("city", prefix),
            postalCode = value.stringUpdate("postalCode", prefix),
            country = value.stringUpdate("country", prefix),
        ),
    )
}
