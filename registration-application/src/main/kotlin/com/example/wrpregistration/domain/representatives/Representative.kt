package com.example.wrpregistration.domain.representatives

import java.time.Instant
import java.util.UUID


data class Representative (
    val internalID: UUID,
    val keycloakID: UUID,
    val email: String,
    val firstName: String,
    val lastName: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val syncedAt: Instant,
    val emailVerified: Boolean = false,
    val active: Boolean = true,
    val orgInternalId: UUID? = null,
    val joinedAt: Instant? = null,
){
    init {
        require(email.isNotEmpty()) { "Email must not be empty" }
        require(firstName.isNotEmpty()) { "First name must not be empty" }
        require(lastName.isNotEmpty()) { "Last name must not be empty" }
        require((orgInternalId == null) == (joinedAt == null)) {"Organization and joinedAt must either both exist or both be null"}
    }

    fun joinOrganization(
        orgInternalId: UUID,
        joinedAt: Instant,
    ): Representative {
        if (this.orgInternalId != null) {
            throw RepresentativeAlreadyToOrganization(internalID)
        }

        return copy(
            orgInternalId=orgInternalId,
            joinedAt = joinedAt,
            updatedAt = joinedAt,
        )
    }
}


class RepresentativeAlreadyToOrganization(
    val representativeId: UUID,
): RuntimeException("Representative $representativeId already belongs to an Organization",)
