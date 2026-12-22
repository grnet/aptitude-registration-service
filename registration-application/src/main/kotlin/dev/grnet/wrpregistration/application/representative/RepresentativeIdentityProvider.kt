package dev.grnet.wrpregistration.application.representative

import java.util.UUID

class NewRepresentativeIdentity(
    val email: String,
    val firstName: String,
    val lastName: String,
    val password: String,
) {
    init {
        require(email.isNotBlank()) {
            "Representative email must not be blank"
        }
        require(firstName.isNotBlank()) {
            "Representative first name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "Representative last name must not be blank"
        }
        require(password.isNotBlank()) {
            "Representative password must not be blank"
        }
    }

    override fun toString(): String =
        "NewRepresentativeIdentity(" +
            "email=$email, " +
            "firstName=$firstName, " +
            "lastName=$lastName, " +
            "password=[REDACTED])"
}

interface RepresentativeIdentityProvider {
    fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID

    /**
     * Replaces the names and password of a Representative whose
     * registration has not been completed yet (email not verified).
     *
     * Used when the same email address registers again before
     * validating its code. The account stays disabled until the new
     * code is validated.
     */
    fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    )

    /**
     * Finds an account with exactly this email address that a
     * registration left behind: disabled and with an unverified email,
     * as [createUnverifiedRepresentative] creates it. Returns its ID, or
     * null when there is none.
     *
     * Enabled or verified accounts are never returned, so an account
     * that someone else created (for example an administrator) cannot
     * be taken over by registering with its email address.
     */
    fun findLeftOverUnverifiedRepresentative(email: String): UUID?

    /**
     * Deletes a Representative that [createUnverifiedRepresentative]
     * has just created, when the rest of the registration fails.
     *
     * Without it the account stays in the identity provider while the
     * database rolls back, and every new registration with the same
     * email address gets a conflict. Deleting an account that no longer
     * exists succeeds.
     */
    fun deleteUnverifiedRepresentative(representativeKeycloakId: UUID)

    /**
     * Marks the current email as verified in the identity provider.
     *
     * [accountEnabled] decides whether the account can log in afterwards.
     * It must be false when the registrar has deactivated the
     * Representative, so that verifying the email never reopens a
     * deactivated account.
     */
    fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    )
}
