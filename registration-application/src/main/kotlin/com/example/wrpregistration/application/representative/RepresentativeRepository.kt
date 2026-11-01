package com.example.wrpregistration.application.representative

import com.example.wrpregistration.domain.representatives.Representative

import java.util.UUID

interface RepresentativeRepository {

    fun existsByEmail(
        email: String,
    ): Boolean

    fun findByEmail(
        email: String,
    ): Representative?

    fun findByKeycloakId(
        keycloakId: UUID,
    ): Representative?

    fun findRepresentativesByOrganizationId(
        orgInternalId: UUID,
    ): List<Representative>

    fun findByInternalIdForUpdate(
        internalId: UUID,
    ): Representative?

    fun save(
        representative: Representative,
    )
}
