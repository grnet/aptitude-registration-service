package dev.grnet.wrpregistration.application.organization

import java.util.UUID

/**
 * A change to one field in a JSON merge patch: the field is left out
 * ([Unchanged]), given a value ([Set]) or given null ([Clear]).
 */
sealed interface FieldUpdate<out T> {
    data object Unchanged : FieldUpdate<Nothing>

    data class Set<T>(
        val value: T,
    ) : FieldUpdate<T>

    data object Clear : FieldUpdate<Nothing>
}

/**
 * Edits the details of the User's own Organization. The ID and the name
 * come from the Organization list and cannot be edited.
 */
data class UpdateOrganizationCommand(
    val representativeKeycloakId: UUID,
    val legalName: FieldUpdate<String> = FieldUpdate.Unchanged,
    val address: FieldUpdate<AddressUpdate> = FieldUpdate.Unchanged,
    val website: FieldUpdate<String> = FieldUpdate.Unchanged,
    val contactEmail: FieldUpdate<String> = FieldUpdate.Unchanged,
)

data class AddressUpdate(
    val street: FieldUpdate<String> = FieldUpdate.Unchanged,
    val city: FieldUpdate<String> = FieldUpdate.Unchanged,
    val postalCode: FieldUpdate<String> = FieldUpdate.Unchanged,
    val country: FieldUpdate<String> = FieldUpdate.Unchanged,
)

class InvalidOrganizationUpdate(
    val reason: String,
) : RuntimeException(reason)
