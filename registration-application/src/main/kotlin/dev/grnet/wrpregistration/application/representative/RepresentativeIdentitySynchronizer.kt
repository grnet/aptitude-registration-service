package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** Name and email address of a User as the authentication service reports them in an access token. */
data class RepresentativeIdentityClaims(
    val keycloakId: UUID,
    val email: String?,
    val firstName: String?,
    val lastName: String?,
)

/**
 * Keeps the backend copy of a User's name and email address equal to the
 * authentication service, which is authoritative for them.
 *
 * Runs on every authenticated request. It writes only when a value
 * changed, ignores tokens of unknown Users, and keeps the stored value of
 * any claim that the token lacks.
 */
@Transactional
class RepresentativeIdentitySynchronizer(
    private val representativeRepository: RepresentativeRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    /** Returns true when the stored name or email address was updated. */
    fun synchronize(claims: RepresentativeIdentityClaims): Boolean {
        val current = representativeRepository.findByKeycloakId(claims.keycloakId) ?: return false
        if (!differs(current, claims)) {
            return false
        }

        // Lock the row and compare again, so that a concurrent change
        // (e.g. email validation) is not overwritten with stale data.
        val locked = representativeRepository.findByInternalIdForUpdate(current.internalID) ?: return false
        if (!differs(locked, claims)) {
            return false
        }

        val now = clock.instant()
        representativeRepository.save(
            locked.synchronizeIdentity(
                email = claims.email.orKeep(locked.email),
                firstName = claims.firstName.orKeep(locked.firstName),
                lastName = claims.lastName.orKeep(locked.lastName),
                syncedAt = if (now.isBefore(locked.updatedAt)) locked.updatedAt else now,
            ),
        )
        return true
    }

    private fun differs(
        representative: Representative,
        claims: RepresentativeIdentityClaims,
    ): Boolean =
        claims.email.orKeep(representative.email) != representative.email ||
            claims.firstName.orKeep(representative.firstName) != representative.firstName ||
            claims.lastName.orKeep(representative.lastName) != representative.lastName

    private fun String?.orKeep(stored: String): String = this?.takeIf { it.isNotBlank() } ?: stored
}
