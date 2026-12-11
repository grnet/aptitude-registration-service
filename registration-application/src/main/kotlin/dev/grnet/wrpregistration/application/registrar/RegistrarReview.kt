package dev.grnet.wrpregistration.application.registrar

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationRepository
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

interface RegistrarApplicationLookup {
    fun findForReview(id: UUID): RegistrationApplication?
}

data class RegistrarReview(
    val application: RegistrationApplication,
    val submittedDataJson: String?,
)

class RegistrarApplicationMissing : RuntimeException()

class RegistrarDecisionConflict : RuntimeException()

@Service
class RegistrarReviewService(
    private val lookUp: RegistrarApplicationLookup,
    private val queries: RegistrationApplicationQueryRepository,
    private val repository: RegistrationApplicationRepository,
    private val journal: EventJournal,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun review(id: UUID): RegistrarReview {
        val application = findApplication(id)
        return RegistrarReview(
            application = application,
            submittedDataJson = queries.findApplicationDataJson(id, application.organizationInternalId),
        )
    }

    @Transactional
    fun reject(
        id: UUID,
        subject: String,
        reason: String,
    ) {
        val application = findApplication(id)
        val now = clock.instant()
        val actor = ApplicationTransitionActor.Registrar(subject)
//        val change = application.reject(reason, now, actor)

//        if (!repository.applyStateChange(change)) {
//            throw RegistrarDecisionConflict()
//        }
//        journal.record(
//            AuditEvent(
//                action = "application.rejected",
//                at = now,
//                actor = EventActor.Registrar(subject),
//                organizationId = application.organizationInternalId,
//                application = id,
//                reason = reason,
//            ),
//            EventNotification(
//                subject = "Registration Application rejected",
//                body = "Open the registration portal for the outcome of application $id.",
//            ),
//        )
    }

    @Transactional
    fun accept(
        id: UUID,
        subject: String,
    ) {
        val application = findApplication(id)
        val now = clock.instant()
        val actor = ApplicationTransitionActor.Registrar(subject)
        val change = application.accept(now, actor)

        if (!repository.applyStateChange(change)) {
            throw RegistrarDecisionConflict()
        }
        journal.record(
            AuditEvent(
                action = "application.accepted",
                at = now,
                actor = EventActor.Registrar(subject),
                organizationId = application.organizationInternalId,
                application = id,
            ),
            EventNotification(
                subject = "Registration Application accepted",
                body = "Registration Application with id: $id has been accepted",
            ),
        )
    }

    private fun findApplication(id: UUID): RegistrationApplication = lookUp.findForReview(id) ?: throw RegistrarApplicationMissing()
}
