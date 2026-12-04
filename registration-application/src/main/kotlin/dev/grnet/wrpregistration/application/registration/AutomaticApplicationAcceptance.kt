package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/**
 * Temporary stand-in for the Entity Registrar: accepts every pending
 * application once it has waited [acceptAfter].
 *
 * Acceptance applies the effects of the application on the Entity
 * Register (see [EntityRegisterUpdater]) and notifies the Organization.
 * Certificates are not requested yet.
 */
@Transactional
class AutomaticApplicationAcceptance(
    private val applicationRepository: RegistrationApplicationRepository,
    private val entityRegisterUpdater: EntityRegisterUpdater,
    private val eventJournal: EventJournal,
    private val clock: Clock,
    private val acceptAfter: Duration,
    private val batchSize: Int = 20,
) {
    init {
        require(!acceptAfter.isNegative) { "The acceptance delay must not be negative" }
        require(batchSize > 0) { "The batch size must be positive" }
    }

    /** Pending applications that have waited long enough, oldest first. */
    @Transactional(readOnly = true)
    fun dueApplications(): List<RegistrationApplication> =
        applicationRepository.findPendingSubmittedBefore(
            submittedBefore = clock.instant().minus(acceptAfter),
            limit = batchSize,
        )

    /**
     * Accepts one application, applies its effects on the Entity Register
     * and emails all members of its Organization. Returns false when the
     * application is no longer pending, for example because it was
     * withdrawn in the meantime. Throws [ApplicationAcceptanceRefused],
     * and changes nothing, when its effects can no longer be applied.
     */
    fun accept(application: RegistrationApplication): Boolean {
        val change = application.accept(clock.instant(), AUTOMATED)
        if (!applicationRepository.applyStateChange(change)) {
            return false
        }

        val accepted = change.application
        val applied = entityRegisterUpdater.apply(accepted, accepted.updatedAt, AUTOMATED.name)

        eventJournal.record(
            AuditEvent(
                action = applied.change.auditAction,
                at = accepted.updatedAt,
                actor = EventActor.Registrar(AUTOMATED.name),
                organizationId = accepted.organizationInternalId,
                application = accepted.id,
                record = applied.recordId,
            ),
        )
        eventJournal.record(
            AuditEvent(
                action = "application.accepted",
                at = accepted.updatedAt,
                actor = EventActor.Registrar(AUTOMATED.name),
                organizationId = accepted.organizationInternalId,
                application = accepted.id,
            ),
            EventNotification(
                subject = "Application accepted for WRP ${accepted.wrpId}",
                body =
                    "The application to ${accepted.describeRequest()}, submitted by " +
                        "${accepted.submittedByName}, was accepted.",
            ),
        )
        return true
    }

    private companion object {
        val AUTOMATED = ApplicationTransitionActor.Registrar("automated")
    }
}
