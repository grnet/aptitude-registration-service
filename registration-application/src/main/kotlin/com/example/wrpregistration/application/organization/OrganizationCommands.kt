package com.example.wrpregistration.application.organization

import com.example.wrpregistration.domain.organization.PostalAddress
import java.util.UUID

data class OrganizationCommands(
    val representativeKeycloakId: UUID,
    val orgId: String,
    val name: String,
    val legalName: String? = null,
    val address: PostalAddress? = null,
    val website: String? = null,
    val email: String? = null,
)

sealed interface FieldUpdate<out T> {
    data object Unchanged : FieldUpdate<Nothing>

    data class Set<T> (
        val value: T,
    ) : FieldUpdate<T>

    data object Clear : FieldUpdate<Nothing>

}

data class UpdateOrganizationCommand(
    val representativeKeycloakId: UUID,
    val orgId: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val name: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val legalName: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val address: FieldUpdate<AddressUpdate> =
        FieldUpdate.Unchanged,
    val website: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val contactEmail: FieldUpdate<String> =
        FieldUpdate.Unchanged,
)

data class AddressUpdate(
    val street: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val city: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val postalCode: FieldUpdate<String> =
        FieldUpdate.Unchanged,
    val country: FieldUpdate<String> =
        FieldUpdate.Unchanged,
)