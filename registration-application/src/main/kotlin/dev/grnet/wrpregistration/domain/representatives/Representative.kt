package dev.grnet.wrpregistration.domain.representatives

import java.time.Instant
import java.util.UUID

data class Representative(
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
) {
    init {
        require(email.isNotEmpty()) { "Email must not be empty" }
        require(firstName.isNotEmpty()) { "First name must not be empty" }
        require(lastName.isNotEmpty()) { "Last name must not be empty" }
        require((orgInternalId == null) == (joinedAt == null)) { "Organization and joinedAt must either both exist or both be null" }
    }

    /** Marks the Representative's registration email as verified. */
    fun verifyEmail(verifiedAt: Instant): Representative {
        requireValidChangeTime(verifiedAt)

        return copy(
            emailVerified = true,
            updatedAt = verifiedAt,
            syncedAt = verifiedAt,
        )
    }

    /** Replaces the verified email address after validation. */
    fun changeEmail(
        newEmail: String,
        changedAt: Instant,
    ): Representative {
        require(newEmail.isNotBlank()) {
            "New email must not be blank"
        }
        requireValidChangeTime(changedAt)

        return copy(
            email = newEmail,
            emailVerified = true,
            updatedAt = changedAt,
            syncedAt = changedAt,
        )
    }

    /** Changes the Representative's first and last names. */
    fun changeNames(
        firstName: String,
        lastName: String,
        changedAt: Instant,
    ): Representative {
        require(firstName.isNotBlank()) {
            "First name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "Last name must not be blank"
        }
        requireValidChangeTime(changedAt)

        return copy(
            firstName = firstName,
            lastName = lastName,
            updatedAt = changedAt,
            syncedAt = changedAt,
        )
    }

    /** Assigns the Representative to an Organization exactly once. */
    fun joinOrganization(
        orgInternalId: UUID,
        joinedAt: Instant,
    ): Representative {
        if (this.orgInternalId != null) {
            throw RepresentativeAlreadyToOrganization(internalID)
        }

        return copy(
            orgInternalId = orgInternalId,
            joinedAt = joinedAt,
            updatedAt = joinedAt,
        )
    }

    private fun requireValidChangeTime(changedAt: Instant) {
        require(!changedAt.isBefore(updatedAt)) {
            "Representative change cannot happen before the previous update"
        }
    }
}

class RepresentativeAlreadyToOrganization(
    val representativeId: UUID,
) : RuntimeException("Representative $representativeId already belongs to an Organization")
