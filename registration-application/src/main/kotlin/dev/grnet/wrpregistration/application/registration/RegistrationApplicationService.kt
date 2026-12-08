package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationStateChange
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.InvalidApplicationStateTransition
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

data class WithdrawRegistrationApplicationCommand(
    val representativeKeycloakId: UUID,
    val applicationId: UUID,
)

data class ListRegistrationApplicationsQuery(
    val representativeKeycloakId: UUID,
    val state: ApplicationState? = null,
    val intent: ApplicationIntent? = null,
    val limit: Int = 50,
    val offset: Int = 0,
)

data class GetRegistrationApplicationQuery(
    val representativeKeycloakId: UUID,
    val applicationId: UUID,
)

data class RegistrationApplicationData(
    val canonicalJson: String,
    val identifiers: Set<String>,
) {
    init {
        require(canonicalJson.isNotBlank()) {
            "Canonical application data must not be blank"
        }
        require(identifiers.isNotEmpty()) {
            "Application data must contain an identifier"
        }
        require(identifiers.none(String::isBlank)) {
            "Application identifiers must not be blank"
        }
    }
}

sealed interface SubmitRegistrationApplicationCommand {
    val representativeKeycloakId: UUID
    val wrpId: String

    data class Create(
        override val representativeKeycloakId: UUID,
        override val wrpId: String,
        val data: RegistrationApplicationData,
    ) : SubmitRegistrationApplicationCommand

    data class Edit(
        override val representativeKeycloakId: UUID,
        override val wrpId: String,
        val data: RegistrationApplicationData,
    ) : SubmitRegistrationApplicationCommand

    data class Revoke(
        override val representativeKeycloakId: UUID,
        override val wrpId: String,
    ) : SubmitRegistrationApplicationCommand
}

data class RegistrationApplicationDetails(
    val application: RegistrationApplication,
    val history: List<ApplicationTransition>,
    val dataJson: String?,
)

@Transactional
class RegistrationApplicationService(
    private val applicationRepository: RegistrationApplicationRepository,
    private val applicationQueryRepository: RegistrationApplicationQueryRepository,
    private val representativeRepository: RepresentativeRepository,
    private val publishedRegistrationRecordRepository: PublishedRegistrationRecordRepository,
    private val eventJournal: EventJournal,
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> UUID = UUID::randomUUID,
) {
    /**
     * Withdraws a pending application owned by the Representative's
     * Organization. All members of the Organization are notified by email.
     */
    fun withdraw(command: WithdrawRegistrationApplicationCommand): RegistrationApplication {
        val representative = findRepresentative(command.representativeKeycloakId)

        val organizationInternalId = organizationInternalId(representative)

        val application =
            findApplication(
                applicationId = command.applicationId,
                organizationInternalId = organizationInternalId,
            )

        val applicationChange = withdrawApplication(application, representative)

        if (!applicationRepository.applyStateChange(applicationChange)) {
            throw RegistrationApplicationNotPending(applicationId = application.id)
        }

        val withdrawn = applicationChange.application
        notifyOrganization(
            application = withdrawn,
            representative = representative,
            action = "application.withdrawn",
            subject = "Withdrawn: ${withdrawn.subjectOfRequest()}",
            body =
                "${describe(representative)} withdrew the pending application to " +
                    "${withdrawn.describeRequest()}.",
        )

        return withdrawn
    }

    /**
     * Validates and stores a create, edit, or revoke application as
     * pending. Pending applications of the Organization for the same
     * WRP ID are withdrawn: the latest application replaces them. All
     * members of the Organization are notified by email.
     */
    fun submit(command: SubmitRegistrationApplicationCommand): RegistrationApplicationDetails {
        val representative =
            findRepresentative(
                command.representativeKeycloakId,
            )
        val organizationInternalId =
            organizationInternalId(representative)

        val submission =
            resolveSubmission(
                command = command,
                organizationInternalId = organizationInternalId,
            )

        val stateChange =
            RegistrationApplication.create(
                id = idGenerator(),
                organizationInternalId = organizationInternalId,
                intent = submission.intent,
                wrpId = command.wrpId,
                submittedByInternalId = representative.internalID,
                submittedByName =
                    "${representative.firstName} ${representative.lastName}",
                createdAt = clock.instant(),
            )

        val replaced =
            replacePendingApplications(
                organizationInternalId = organizationInternalId,
                wrpId = command.wrpId,
                representative = representative,
                replacedBy = stateChange.application.id,
            )

        applicationRepository.create(
            NewRegistrationApplication(
                stateChange = stateChange,
                targetRecordId = submission.targetRecordId,
                canonicalDataJson = submission.canonicalDataJson,
            ),
        )

        val submitted = stateChange.application
        notifyOrganization(
            application = submitted,
            representative = representative,
            action = "application.submitted",
            subject = "Submitted: ${submitted.subjectOfRequest()}",
            body =
                "${describe(representative)} applied to ${submitted.describeRequest()}. " +
                    "The application is pending." +
                    replacedNote(replaced.size),
        )

        return RegistrationApplicationDetails(
            application = stateChange.application,
            history = listOf(stateChange.transition),
            dataJson = submission.canonicalDataJson,
        )
    }

    /** Lists applications visible to the authenticated Representative's Organization. */
    @Transactional(readOnly = true)
    fun list(query: ListRegistrationApplicationsQuery): RegistrationApplicationPage {
        val representative =
            findRepresentative(
                query.representativeKeycloakId,
            )
        val organizationInternalId =
            organizationInternalId(representative)

        return applicationQueryRepository.findAll(
            RegistrationApplicationQuery(
                organizationInternalId = organizationInternalId,
                state = query.state,
                intent = query.intent,
                limit = query.limit,
                offset = query.offset,
            ),
        )
    }

    /** Returns one application, its submitted data, and transition history. */
    @Transactional(readOnly = true)
    fun get(query: GetRegistrationApplicationQuery): RegistrationApplicationDetails {
        val representative =
            findRepresentative(
                query.representativeKeycloakId,
            )
        val organizationInternalId =
            organizationInternalId(representative)

        val application =
            findApplication(
                applicationId = query.applicationId,
                organizationInternalId = organizationInternalId,
            )

        val history =
            applicationQueryRepository.findApplicationHistory(
                applicationId = application.id,
                organizationInternalId = organizationInternalId,
            )

        val dataJson =
            applicationQueryRepository.findApplicationDataJson(
                applicationId = application.id,
                organizationInternalId = organizationInternalId,
            )

        return RegistrationApplicationDetails(
            application = application,
            history = history,
            dataJson = dataJson,
        )
    }

    /** Records the transition and emails all members of the Organization. */
    private fun notifyOrganization(
        application: RegistrationApplication,
        representative: Representative,
        action: String,
        subject: String,
        body: String,
    ) {
        eventJournal.record(
            AuditEvent(
                action = action,
                at = application.updatedAt,
                actor = EventActor.Member(representative.internalID),
                organizationId = application.organizationInternalId,
                representative = representative.internalID,
                application = application.id,
            ),
            EventNotification(subject = subject, body = body),
        )
    }

    /**
     * Withdraws the Organization's pending applications for [wrpId], so
     * that only the latest one stays pending. They are logged, and the
     * email of the new application mentions them.
     */
    private fun replacePendingApplications(
        organizationInternalId: UUID,
        wrpId: String,
        representative: Representative,
        replacedBy: UUID,
    ): List<RegistrationApplication> =
        applicationRepository
            .findPendingForWrpId(organizationInternalId, wrpId)
            .mapNotNull { pending ->
                val change = withdrawApplication(pending, representative)
                if (!applicationRepository.applyStateChange(change)) {
                    // Accepted or withdrawn in the meantime.
                    return@mapNotNull null
                }
                eventJournal.record(
                    AuditEvent(
                        action = "application.withdrawn",
                        at = change.application.updatedAt,
                        actor = EventActor.Member(representative.internalID),
                        organizationId = organizationInternalId,
                        representative = representative.internalID,
                        application = pending.id,
                        reason = "Replaced by application $replacedBy",
                    ),
                )
                change.application
            }

    private fun replacedNote(count: Int): String =
        when (count) {
            0 -> ""
            1 -> " It replaces the pending application for the same WRP, which is withdrawn."
            else -> " It replaces the $count pending applications for the same WRP, which are withdrawn."
        }

    private fun describe(representative: Representative): String =
        "${representative.firstName} ${representative.lastName} (${representative.email})"

    private fun findRepresentative(keycloakId: UUID): Representative =
        representativeRepository.findByKeycloakId(keycloakId) ?: throw ApplicationAccessDenied(keycloakId)

    private fun withdrawApplication(
        application: RegistrationApplication,
        representative: Representative,
    ): ApplicationStateChange =
        try {
            application.withdraw(
                withdrawnAt = clock.instant(),
                actor = ApplicationTransitionActor.Representative(internalId = representative.internalID),
            )
        } catch (
            exception: InvalidApplicationStateTransition,
        ) {
            throw RegistrationApplicationNotPending(applicationId = application.id, cause = exception)
        }

    private fun organizationInternalId(representative: Representative): UUID =
        representative.orgInternalId
            ?: throw ApplicationAccessDenied(
                representative.keycloakID,
            )

    private fun findApplication(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication =
        applicationRepository.findByIdForOrganization(
            applicationId = applicationId,
            organizationInternalId = organizationInternalId,
        ) ?: throw RegistrationApplicationNotFound(
            applicationId = applicationId,
        )

    private data class ResolvedSubmission(
        val intent: ApplicationIntent,
        val targetRecordId: UUID?,
        val canonicalDataJson: String?,
    )

    private fun resolveSubmission(
        command: SubmitRegistrationApplicationCommand,
        organizationInternalId: UUID,
    ): ResolvedSubmission =
        when (command) {
            is SubmitRegistrationApplicationCommand.Create -> {
                validateWrpIdentifier(
                    wrpId = command.wrpId,
                    data = command.data,
                )

                if (
                    publishedRegistrationRecordRepository.findByWrpId(
                        command.wrpId,
                    ) != null
                ) {
                    throw RegistrationRecordAlreadyPublished(
                        command.wrpId,
                    )
                }

                ResolvedSubmission(
                    intent = ApplicationIntent.CREATE,
                    targetRecordId = null,
                    canonicalDataJson = command.data.canonicalJson,
                )
            }

            is SubmitRegistrationApplicationCommand.Edit -> {
                validateWrpIdentifier(
                    wrpId = command.wrpId,
                    data = command.data,
                )

                val record =
                    findOwnedPublishedRecord(
                        wrpId = command.wrpId,
                        organizationInternalId = organizationInternalId,
                    )

                ResolvedSubmission(
                    intent = ApplicationIntent.EDIT,
                    targetRecordId = record.id,
                    canonicalDataJson = command.data.canonicalJson,
                )
            }

            is SubmitRegistrationApplicationCommand.Revoke -> {
                val record =
                    findOwnedPublishedRecord(
                        wrpId = command.wrpId,
                        organizationInternalId = organizationInternalId,
                    )

                ResolvedSubmission(
                    intent = ApplicationIntent.REVOKE,
                    targetRecordId = record.id,
                    canonicalDataJson = null,
                )
            }
        }

    private fun validateWrpIdentifier(
        wrpId: String,
        data: RegistrationApplicationData,
    ) {
        if (wrpId !in data.identifiers) {
            throw RegistrationApplicationIdentifierMismatch(wrpId)
        }
    }

    private fun findOwnedPublishedRecord(
        wrpId: String,
        organizationInternalId: UUID,
    ): PublishedRegistrationRecord {
        val record =
            publishedRegistrationRecordRepository.findByWrpId(wrpId)

        if (
            record == null ||
            record.organizationInternalId != organizationInternalId
        ) {
            throw PublishedRegistrationRecordNotFound(wrpId)
        }

        return record
    }
}

class ApplicationAccessDenied(
    val representativeKeycloakId: UUID,
) : RuntimeException(
        "Representative cannot access registration applications",
    )

class RegistrationApplicationNotFound(
    val applicationId: UUID,
) : RuntimeException(
        "Registration application $applicationId was not found",
    )

class RegistrationApplicationNotPending(
    val applicationId: UUID,
    cause: Throwable? = null,
) : RuntimeException(
        "Registration application $applicationId is not pending",
        cause,
    )

class RegistrationRecordAlreadyPublished(
    val wrpId: String,
) : RuntimeException(
        "A published registration record already exists for WRP ID $wrpId",
    )

class PublishedRegistrationRecordNotFound(
    val wrpId: String,
) : RuntimeException(
        "Published registration record $wrpId was not found",
    )

class RegistrationApplicationIdentifierMismatch(
    val wrpId: String,
) : RuntimeException(
        "Application data does not contain WRP ID $wrpId",
    )
