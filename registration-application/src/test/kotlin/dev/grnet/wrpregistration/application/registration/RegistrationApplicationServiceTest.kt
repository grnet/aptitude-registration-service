package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.AuditEntry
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
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegistrationApplicationServiceTest {
    private val now =
        Instant.parse("2026-10-30T12:00:00Z")

    private val clock =
        Clock.fixed(now, ZoneOffset.UTC)

    private val applicationId =
        UUID.fromString(
            "5f789f81-0066-43ef-b753-eb872a97f165",
        )

    private val organizationInternalId =
        UUID.fromString(
            "13b573d1-8577-4c37-b3d3-c434bd40a28d",
        )

    private val representativeInternalId =
        UUID.fromString(
            "461d58bc-830d-45ad-b81d-e060fb545135",
        )

    private val representativeKeycloakId =
        UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )

    private val recordId =
        UUID.fromString(
            "37641dd0-83b0-4aa0-878f-9cafcb558791",
        )

    private val journal = FakeEventJournal()

    @Test
    fun `withdraws pending application`() {
        val representative =
            representative(
                organizationInternalId,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        val result = service.withdraw(command())

        assertEquals(
            ApplicationState.WITHDRAWN,
            result.state,
        )
        assertEquals(now, result.updatedAt)
        assertEquals(
            applicationId,
            applicationRepository.requestedApplicationId,
        )
        assertEquals(
            organizationInternalId,
            applicationRepository.requestedOrganizationId,
        )

        val appliedChange =
            assertNotNull(
                applicationRepository.appliedChange,
            )

        assertEquals(
            ApplicationState.PENDING,
            appliedChange.transition.from,
        )
        assertEquals(
            ApplicationState.WITHDRAWN,
            appliedChange.transition.to,
        )
        assertEquals(now, appliedChange.transition.at)
        assertEquals(
            ApplicationTransitionActor.Representative(
                representativeInternalId,
            ),
            appliedChange.transition.actor,
        )
    }

    @Test
    fun `withdrawal is recorded and emailed to all members of the organization`() {
        val service =
            service(
                FakeRegistrationApplicationRepository(application = application()),
                FakeRepresentativeRepository(representative(organizationInternalId)),
            )

        service.withdraw(command())

        val (event, notification) = journal.recorded.single()
        assertEquals(
            AuditEvent(
                action = "application.withdrawn",
                at = now,
                actor = EventActor.Member(representativeInternalId),
                organizationId = organizationInternalId,
                representative = representativeInternalId,
                application = applicationId,
            ),
            event,
        )
        val email = assertNotNull(notification)
        assertNull(email.onlyRecipient)
        assertNull(email.excludeRecipient)
        assertEquals("Withdrawn: registration of wrp-acme", email.subject)
        assertEquals(
            "Maria Example (representative@example.com) withdrew the pending application to register the WRP wrp-acme.",
            email.body,
        )
    }

    @Test
    fun `denies representative without organization`() {
        val representative =
            representative(
                organizationInternalId = null,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        assertFailsWith<ApplicationAccessDenied> {
            service.withdraw(command())
        }

        assertNull(
            applicationRepository.requestedApplicationId,
        )
        assertNull(applicationRepository.appliedChange)
    }

    @Test
    fun `denies unknown representative`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative = null,
                ),
            )

        assertFailsWith<ApplicationAccessDenied> {
            service.withdraw(command())
        }

        assertNull(
            applicationRepository.requestedApplicationId,
        )
        assertNull(applicationRepository.appliedChange)
    }

    @Test
    fun `rejects application outside representative organization`() {
        val representative =
            representative(
                organizationInternalId,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = null,
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        assertFailsWith<RegistrationApplicationNotFound> {
            service.withdraw(command())
        }

        assertNull(applicationRepository.appliedChange)
    }

    @Test
    fun `rejects application that is already final`() {
        val representative =
            representative(
                organizationInternalId,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application =
                    application(
                        state = ApplicationState.ACCEPTED,
                    ),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        assertFailsWith<RegistrationApplicationNotPending> {
            service.withdraw(command())
        }

        assertNull(applicationRepository.appliedChange)
    }

    @Test
    fun `rejects concurrent state change`() {
        val representative =
            representative(
                organizationInternalId,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
                applyResult = false,
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        assertFailsWith<RegistrationApplicationNotPending> {
            service.withdraw(command())
        }

        assertNotNull(applicationRepository.appliedChange)
        assertTrue(journal.recorded.isEmpty())
    }

    @Test
    fun `lists applications of representative organization`() {
        val representative =
            representative(
                organizationInternalId,
            )
        val expectedPage =
            RegistrationApplicationPage(
                items = listOf(application()),
                total = 1,
                limit = 20,
                offset = 5,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
                queryResult = expectedPage,
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        val result =
            service.list(
                ListRegistrationApplicationsQuery(
                    representativeKeycloakId =
                    representativeKeycloakId,
                    state = ApplicationState.PENDING,
                    intent = ApplicationIntent.CREATE,
                    limit = 20,
                    offset = 5,
                ),
            )

        assertEquals(expectedPage, result)
        assertEquals(
            RegistrationApplicationQuery(
                organizationInternalId =
                organizationInternalId,
                state = ApplicationState.PENDING,
                intent = ApplicationIntent.CREATE,
                limit = 20,
                offset = 5,
            ),
            applicationRepository.requestedQuery,
        )
    }

    @Test
    fun `denies application listing without organization`() {
        val representative =
            representative(
                organizationInternalId = null,
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative),
            )

        assertFailsWith<ApplicationAccessDenied> {
            service.list(
                ListRegistrationApplicationsQuery(
                    representativeKeycloakId =
                    representativeKeycloakId,
                ),
            )
        }

        assertNull(applicationRepository.requestedQuery)
    }

    @Test
    fun `gets application of representative organization`() {
        val expectedApplication = application()
        val expectedDataJson =
            "{\"identifier\":[{\"identifier\":\"example-wrp\"}]}"
        val expectedHistory =
            listOf(
                ApplicationTransition(
                    from = null,
                    to = ApplicationState.PENDING,
                    at = expectedApplication.createdAt,
                    actor =
                        ApplicationTransitionActor.Representative(
                            representativeInternalId,
                        ),
                ),
            )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = expectedApplication,
                history = expectedHistory,
                dataJson = expectedDataJson,
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
            )

        val result =
            service.get(
                GetRegistrationApplicationQuery(
                    representativeKeycloakId =
                    representativeKeycloakId,
                    applicationId = applicationId,
                ),
            )

        assertEquals(
            RegistrationApplicationDetails(
                application = expectedApplication,
                history = expectedHistory,
                dataJson = expectedDataJson,
            ),
            result,
        )
        assertEquals(
            applicationId,
            applicationRepository.requestedApplicationId,
        )
        assertEquals(
            organizationInternalId,
            applicationRepository.requestedOrganizationId,
        )
        assertEquals(
            applicationId,
            applicationRepository.requestedHistoryApplicationId,
        )
        assertEquals(
            organizationInternalId,
            applicationRepository.requestedHistoryOrganizationId,
        )
        assertEquals(
            applicationId,
            applicationRepository.requestedDataApplicationId,
        )
        assertEquals(
            organizationInternalId,
            applicationRepository.requestedDataOrganizationId,
        )
    }

    @Test
    fun `does not get application outside representative organization`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = null,
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
            )

        assertFailsWith<RegistrationApplicationNotFound> {
            service.get(
                GetRegistrationApplicationQuery(
                    representativeKeycloakId =
                    representativeKeycloakId,
                    applicationId = applicationId,
                ),
            )
        }

        assertEquals(
            applicationId,
            applicationRepository.requestedApplicationId,
        )
        assertEquals(
            organizationInternalId,
            applicationRepository.requestedOrganizationId,
        )
    }

    @Test
    fun `denies getting application without organization`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId = null),
                ),
            )

        assertFailsWith<ApplicationAccessDenied> {
            service.get(
                GetRegistrationApplicationQuery(
                    representativeKeycloakId =
                    representativeKeycloakId,
                    applicationId = applicationId,
                ),
            )
        }

        assertNull(applicationRepository.requestedApplicationId)
        assertNull(applicationRepository.requestedOrganizationId)
    }

    @Test
    fun `submits create application with fixed identity and time`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val recordRepository =
            FakePublishedRegistrationRecordRepository(record = null)
        val service =
            service(
                applicationRepository = applicationRepository,
                representativeRepository =
                    FakeRepresentativeRepository(
                        representative(organizationInternalId),
                    ),
                publishedRecordRepository = recordRepository,
            )

        val result =
            service.submit(
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data = submissionData(),
                ),
            )
        val submittedApplication = result.application

        assertEquals(applicationId, submittedApplication.id)
        assertEquals(ApplicationIntent.CREATE, submittedApplication.intent)
        assertEquals(ApplicationState.PENDING, submittedApplication.state)
        assertEquals(
            organizationInternalId,
            submittedApplication.organizationInternalId,
        )
        assertEquals(
            representativeInternalId,
            submittedApplication.submittedByInternalId,
        )
        assertEquals("Maria Example", submittedApplication.submittedByName)
        assertEquals(now, submittedApplication.createdAt)
        assertEquals(now, submittedApplication.updatedAt)
        assertEquals(submissionData().canonicalJson, result.dataJson)
        assertEquals("wrp-acme", recordRepository.requestedWrpId)

        val persisted =
            assertNotNull(
                applicationRepository.createdApplication,
            )
        assertEquals(submittedApplication, persisted.stateChange.application)
        assertEquals(null, persisted.targetRecordId)
        assertEquals(submissionData().canonicalJson, persisted.canonicalDataJson)
        assertEquals(null, persisted.stateChange.transition.from)
        assertEquals(ApplicationState.PENDING, persisted.stateChange.transition.to)
        assertEquals(now, persisted.stateChange.transition.at)
        assertEquals(
            listOf(persisted.stateChange.transition),
            result.history,
        )

        val (event, notification) = journal.recorded.single()
        assertEquals(
            AuditEvent(
                action = "application.submitted",
                at = now,
                actor = EventActor.Member(representativeInternalId),
                organizationId = organizationInternalId,
                representative = representativeInternalId,
                application = applicationId,
            ),
            event,
        )
        val email = assertNotNull(notification)
        assertNull(email.onlyRecipient)
        assertNull(email.excludeRecipient)
        assertEquals("Submitted: registration of wrp-acme", email.subject)
        assertEquals(
            "Maria Example (representative@example.com) applied to register the WRP wrp-acme. The application is pending.",
            email.body,
        )
    }

    @Test
    fun `submits edit application for organization record`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val recordRepository =
            FakePublishedRegistrationRecordRepository(
                record = publishedRecord(organizationInternalId),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                recordRepository,
            )

        val result =
            service.submit(
                SubmitRegistrationApplicationCommand.Edit(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data = submissionData(),
                ),
            )

        assertEquals(ApplicationIntent.EDIT, result.application.intent)
        assertEquals(submissionData().canonicalJson, result.dataJson)
        assertEquals(1, result.history.size)
        val persisted =
            assertNotNull(
                applicationRepository.createdApplication,
            )
        assertEquals(recordId, persisted.targetRecordId)
        assertEquals(submissionData().canonicalJson, persisted.canonicalDataJson)
        assertEquals(
            "Maria Example (representative@example.com) applied to edit the WRP wrp-acme. The application is pending.",
            journal.recorded
                .single()
                .second
                ?.body,
        )
    }

    @Test
    fun `a new application withdraws the pending ones for the same WRP`() {
        val older = application().copy(id = UUID.fromString("0b5e3c1e-9f8d-4a39-9d43-6f1c2a7e5b10"), intent = ApplicationIntent.EDIT)
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null, pendingForWrpId = listOf(older))
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative(organizationInternalId)),
                FakePublishedRegistrationRecordRepository(publishedRecord(organizationInternalId)),
            )

        service.submit(
            SubmitRegistrationApplicationCommand.Edit(
                representativeKeycloakId = representativeKeycloakId,
                wrpId = "wrp-acme",
                data = submissionData(),
            ),
        )

        val withdrawal = applicationRepository.appliedChanges.single()
        assertEquals(older.id, withdrawal.application.id)
        assertEquals(ApplicationState.WITHDRAWN, withdrawal.application.state)
        assertEquals(now, withdrawal.transition.at)
        assertEquals(
            ApplicationTransitionActor.Representative(internalId = representativeInternalId),
            withdrawal.transition.actor,
        )
        assertNotNull(applicationRepository.createdApplication)
        val (withdrawn, submitted) = journal.recorded
        assertEquals("application.withdrawn", withdrawn.first.action)
        assertEquals(older.id, withdrawn.first.application)
        assertEquals("Replaced by application $applicationId", withdrawn.first.reason)
        assertNull(withdrawn.second)
        assertEquals("application.submitted", submitted.first.action)
        assertEquals(
            "Maria Example (representative@example.com) applied to edit the WRP wrp-acme. The application is pending. " +
                "It replaces the pending application for the same WRP, which is withdrawn.",
            submitted.second?.body,
        )
    }

    @Test
    fun `a pending application decided in the meantime is not replaced`() {
        val older = application().copy(id = UUID.fromString("0b5e3c1e-9f8d-4a39-9d43-6f1c2a7e5b10"))
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = null,
                applyResult = false,
                pendingForWrpId = listOf(older),
            )
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(representative(organizationInternalId)),
                FakePublishedRegistrationRecordRepository(publishedRecord(organizationInternalId)),
            )

        service.submit(
            SubmitRegistrationApplicationCommand.Revoke(
                representativeKeycloakId = representativeKeycloakId,
                wrpId = "wrp-acme",
            ),
        )

        assertNotNull(applicationRepository.createdApplication)
        assertEquals(listOf("application.submitted"), journal.recorded.map { it.first.action })
        assertEquals(
            "Maria Example (representative@example.com) applied to revoke the WRP wrp-acme. The application is pending.",
            journal.recorded
                .single()
                .second
                ?.body,
        )
    }

    @Test
    fun `submits revoke application without data`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                FakePublishedRegistrationRecordRepository(
                    publishedRecord(organizationInternalId),
                ),
            )

        val result =
            service.submit(
                SubmitRegistrationApplicationCommand.Revoke(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                ),
            )

        assertEquals(ApplicationIntent.REVOKE, result.application.intent)
        assertNull(result.dataJson)
        assertEquals(1, result.history.size)
        val persisted =
            assertNotNull(
                applicationRepository.createdApplication,
            )
        assertEquals(recordId, persisted.targetRecordId)
        assertNull(persisted.canonicalDataJson)
        assertEquals(
            "Maria Example (representative@example.com) applied to revoke the WRP wrp-acme. The application is pending.",
            journal.recorded
                .single()
                .second
                ?.body,
        )
    }

    @Test
    fun `rejects create when published record already exists`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                FakePublishedRegistrationRecordRepository(
                    publishedRecord(organizationInternalId),
                ),
            )

        assertFailsWith<RegistrationRecordAlreadyPublished> {
            service.submit(
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data = submissionData(),
                ),
            )
        }

        assertNull(applicationRepository.createdApplication)
        assertTrue(journal.recorded.isEmpty())
    }

    @Test
    fun `hides record belonging to another organization`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                FakePublishedRegistrationRecordRepository(
                    publishedRecord(UUID.randomUUID()),
                ),
            )

        assertFailsWith<PublishedRegistrationRecordNotFound> {
            service.submit(
                SubmitRegistrationApplicationCommand.Edit(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data = submissionData(),
                ),
            )
        }

        assertNull(applicationRepository.createdApplication)
    }

    @Test
    fun `rejects revoke when published record does not exist`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                FakePublishedRegistrationRecordRepository(record = null),
            )

        assertFailsWith<PublishedRegistrationRecordNotFound> {
            service.submit(
                SubmitRegistrationApplicationCommand.Revoke(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                ),
            )
        }

        assertNull(applicationRepository.createdApplication)
    }

    @Test
    fun `rejects submitted data without requested WRP ID`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(application = null)
        val recordRepository =
            FakePublishedRegistrationRecordRepository(record = null)
        val service =
            service(
                applicationRepository,
                FakeRepresentativeRepository(
                    representative(organizationInternalId),
                ),
                recordRepository,
            )

        assertFailsWith<RegistrationApplicationIdentifierMismatch> {
            service.submit(
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data =
                        RegistrationApplicationData(
                            canonicalJson = "{}",
                            identifiers = setOf("wrp-other"),
                        ),
                ),
            )
        }

        assertNull(recordRepository.requestedWrpId)
        assertNull(applicationRepository.createdApplication)
    }

    private fun command() =
        WithdrawRegistrationApplicationCommand(
            representativeKeycloakId =
            representativeKeycloakId,
            applicationId = applicationId,
        )

    private fun service(
        applicationRepository: FakeRegistrationApplicationRepository,
        representativeRepository: RepresentativeRepository,
        publishedRecordRepository: PublishedRegistrationRecordRepository =
            FakePublishedRegistrationRecordRepository(null),
    ) = RegistrationApplicationService(
        applicationRepository = applicationRepository,
        applicationQueryRepository = applicationRepository,
        representativeRepository = representativeRepository,
        publishedRegistrationRecordRepository =
        publishedRecordRepository,
        eventJournal = journal,
        clock = clock,
        idGenerator = { applicationId },
    )

    private fun submissionData() =
        RegistrationApplicationData(
            canonicalJson =
                "{\"identifier\":[{\"identifier\":\"wrp-acme\"}]}",
            identifiers = setOf("wrp-acme"),
        )

    private fun publishedRecord(ownerOrganizationInternalId: UUID) =
        PublishedRegistrationRecord(
            id = recordId,
            wrpId = "wrp-acme",
            organizationInternalId = ownerOrganizationInternalId,
        )

    private fun application(
        state: ApplicationState =
            ApplicationState.PENDING,
    ) = RegistrationApplication(
        id = applicationId,
        organizationInternalId =
        organizationInternalId,
        intent = ApplicationIntent.CREATE,
        state = state,
        wrpId = "wrp-acme",
        submittedByInternalId =
        representativeInternalId,
        submittedByName = "Maria Example",
        createdAt =
            Instant.parse("2026-10-30T10:00:00Z"),
        updatedAt =
            Instant.parse("2026-10-30T11:00:00Z"),
    )

    private fun representative(organizationInternalId: UUID?) =
        Representative(
            internalID = representativeInternalId,
            keycloakID = representativeKeycloakId,
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            active = true,
            orgInternalId = organizationInternalId,
            joinedAt =
                organizationInternalId?.let {
                    Instant.parse("2026-10-30T09:00:00Z")
                },
            createdAt =
                Instant.parse("2026-10-30T08:00:00Z"),
            updatedAt =
                Instant.parse("2026-10-30T09:00:00Z"),
            syncedAt =
                Instant.parse("2026-10-30T09:00:00Z"),
        )
}

private class FakeRegistrationApplicationRepository(
    private val application: RegistrationApplication?,
    private val applyResult: Boolean = true,
    private val queryResult: RegistrationApplicationPage? = null,
    private val history: List<ApplicationTransition> = emptyList(),
    private val dataJson: String? = null,
    private val pendingForWrpId: List<RegistrationApplication> = emptyList(),
) : RegistrationApplicationRepository,
    RegistrationApplicationQueryRepository {
    var requestedApplicationId: UUID? = null
        private set

    var requestedOrganizationId: UUID? = null
        private set

    var appliedChange: ApplicationStateChange? = null
        private set

    val appliedChanges = mutableListOf<ApplicationStateChange>()

    var requestedQuery: RegistrationApplicationQuery? = null
        private set

    var requestedHistoryApplicationId: UUID? = null
        private set

    var requestedHistoryOrganizationId: UUID? = null
        private set

    var requestedDataApplicationId: UUID? = null
        private set

    var requestedDataOrganizationId: UUID? = null
        private set

    var createdApplication: NewRegistrationApplication? = null
        private set

    override fun create(newApplication: NewRegistrationApplication) {
        createdApplication = newApplication
    }

    override fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication? {
        requestedApplicationId = applicationId
        requestedOrganizationId = organizationInternalId

        return application?.takeIf {
            it.id == applicationId &&
                it.organizationInternalId ==
                organizationInternalId
        }
    }

    override fun findPendingSubmittedBefore(
        submittedBefore: Instant,
        limit: Int,
    ): List<RegistrationApplication> = error("Not used by the application service")

    override fun applyStateChange(change: ApplicationStateChange): Boolean {
        appliedChange = change
        appliedChanges += change
        return applyResult
    }

    override fun findPendingForWrpId(
        organizationInternalId: UUID,
        wrpId: String,
    ): List<RegistrationApplication> =
        pendingForWrpId.filter {
            it.organizationInternalId == organizationInternalId && it.wrpId == wrpId
        }

    override fun findAll(query: RegistrationApplicationQuery): RegistrationApplicationPage {
        requestedQuery = query

        return queryResult
            ?: RegistrationApplicationPage(
                items = emptyList(),
                total = 0,
                limit = query.limit,
                offset = query.offset,
            )
    }

    override fun findApplicationHistory(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): List<ApplicationTransition> {
        requestedHistoryApplicationId = applicationId
        requestedHistoryOrganizationId = organizationInternalId
        return history
    }

    override fun findApplicationDataJson(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): String? {
        requestedDataApplicationId = applicationId
        requestedDataOrganizationId = organizationInternalId
        return dataJson
    }
}

private class FakePublishedRegistrationRecordRepository(
    private val record: PublishedRegistrationRecord?,
) : PublishedRegistrationRecordRepository {
    var requestedWrpId: String? = null
        private set

    override fun findByWrpId(wrpId: String): PublishedRegistrationRecord? {
        requestedWrpId = wrpId
        return record?.takeIf { it.wrpId == wrpId }
    }
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {
    override fun existsByEmail(email: String): Boolean = error("Not used by registration applications")

    override fun findByEmail(email: String): Representative? = error("Not used by registration applications")

    override fun findByKeycloakId(keycloakId: UUID): Representative? =
        representative?.takeIf {
            it.keycloakID == keycloakId
        }

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = emptyList()

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? = representative?.takeIf { it.internalID == internalId }

    override fun save(representative: Representative) = Unit
}

private class FakeEventJournal : EventJournal {
    val recorded = mutableListOf<Pair<AuditEvent, EventNotification?>>()

    override fun record(
        event: AuditEvent,
        notification: EventNotification?,
    ): Long {
        recorded += event to notification
        return recorded.size.toLong()
    }

    override fun list(
        organizationId: UUID?,
        beforeId: Long?,
        limit: Int,
    ): List<AuditEntry> = error("Not used by registration applications")
}
