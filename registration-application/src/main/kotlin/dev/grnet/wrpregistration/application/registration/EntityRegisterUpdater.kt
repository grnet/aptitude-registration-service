package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import java.time.Instant
import java.util.UUID

/** What an accepted application did to the Entity Register. */
enum class RecordChange(
    val auditAction: String,
) {
    PUBLISHED("record.published"),
    EDITED("record.edited"),
    REMOVED("record.removed"),
}

data class AppliedAcceptance(
    val recordId: UUID,
    val change: RecordChange,
)

/**
 * Applies the effects of an accepted application on the Entity Register,
 * in the transaction that accepts it: a create publishes a new record, an
 * edit adds a version of the record, a revoke removes it. Certificates
 * are not handled yet.
 */
interface EntityRegisterUpdater {
    /** Throws [ApplicationAcceptanceRefused] when the effects can no longer be applied. */
    fun apply(
        application: RegistrationApplication,
        acceptedAt: Instant,
        acceptedBy: String,
    ): AppliedAcceptance
}

/** The application cannot be accepted any more; it stays pending. */
class ApplicationAcceptanceRefused(
    val applicationId: UUID,
    reason: String,
) : RuntimeException("Application $applicationId cannot be accepted: $reason")
