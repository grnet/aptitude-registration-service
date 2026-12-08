package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.AuditEntry
import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationStateChange
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutomaticApplicationAcceptanceTest {
    private val now = Instant.parse("2026-12-04T12:00:00Z")
    private val organizationInternalId = UUID.randomUUID()
    private val application =
        RegistrationApplication(
            id = UUID.randomUUID(),
            organizationInternalId = organizationInternalId,
            intent = ApplicationIntent.CREATE,
            state = ApplicationState.PENDING,
            wrpId = "wrp-acme",
            submittedByInternalId = UUID.randomUUID(),
            submittedByName = "Maria Example",
            createdAt = now.minusSeconds(600),
            updatedAt = now.minusSeconds(600),
        )

    @Test
    fun `due applications are those submitted at least the delay ago`() {
        val repository = FakeRepository(due = listOf(application))

        val due = acceptance(repository).dueApplications()

        assertEquals(listOf(application), due)
        assertEquals(now.minus(Duration.ofMinutes(5)), repository.requestedBefore)
        assertEquals(20, repository.requestedLimit)
    }

    @Test
    fun `accepting changes the state, updates the register and emails all members`() {
        val repository = FakeRepository()
        val journal = FakeJournal()
        val updater = FakeUpdater()

        val accepted = acceptance(repository, journal, updater).accept(application)

        assertTrue(accepted)
        val change = assertNotNull(repository.applied)
        assertEquals(ApplicationState.ACCEPTED, change.application.state)
        assertEquals(now, change.transition.at)
        assertEquals(ApplicationTransitionActor.Registrar("automated"), change.transition.actor)

        assertEquals(ApplicationState.ACCEPTED, updater.applied?.state)
        assertEquals("automated", updater.acceptedBy)

        assertEquals(2, journal.recorded.size)
        val (recordEvent, recordNotification) = journal.recorded[0]
        assertEquals(
            AuditEvent(
                action = "record.published",
                at = now,
                actor = EventActor.Registrar("automated"),
                organizationId = organizationInternalId,
                application = application.id,
                record = updater.recordId,
            ),
            recordEvent,
        )
        assertNull(recordNotification)

        val (event, notification) = journal.recorded[1]
        assertEquals(
            AuditEvent(
                action = "application.accepted",
                at = now,
                actor = EventActor.Registrar("automated"),
                organizationId = organizationInternalId,
                application = application.id,
            ),
            event,
        )
        val email = assertNotNull(notification)
        assertNull(email.onlyRecipient)
        assertNull(email.excludeRecipient)
        assertEquals("Accepted: registration of wrp-acme", email.subject)
        assertEquals(
            "The application to register the WRP wrp-acme, submitted by Maria Example, was accepted.",
            email.body,
        )
    }

    @Test
    fun `an application withdrawn in the meantime is left alone`() {
        val journal = FakeJournal()
        val updater = FakeUpdater()

        val accepted = acceptance(FakeRepository(applyResult = false), journal, updater).accept(application)

        assertFalse(accepted)
        assertNull(updater.applied)
        assertTrue(journal.recorded.isEmpty())
    }

    @Test
    fun `a refused acceptance records and emails nothing`() {
        val journal = FakeJournal()
        val updater = FakeUpdater(refuse = true)

        assertFailsWith<ApplicationAcceptanceRefused> {
            acceptance(FakeRepository(), journal, updater).accept(application)
        }

        assertTrue(journal.recorded.isEmpty())
    }

    private fun acceptance(
        repository: FakeRepository,
        journal: FakeJournal = FakeJournal(),
        updater: FakeUpdater = FakeUpdater(),
    ) = AutomaticApplicationAcceptance(
        applicationRepository = repository,
        entityRegisterUpdater = updater,
        eventJournal = journal,
        clock = Clock.fixed(now, ZoneOffset.UTC),
        acceptAfter = Duration.ofMinutes(5),
    )
}

private class FakeRepository(
    private val due: List<RegistrationApplication> = emptyList(),
    private val applyResult: Boolean = true,
) : RegistrationApplicationRepository {
    var requestedBefore: Instant? = null
    var requestedLimit: Int? = null
    var applied: ApplicationStateChange? = null

    override fun findPendingSubmittedBefore(
        submittedBefore: Instant,
        limit: Int,
    ): List<RegistrationApplication> {
        requestedBefore = submittedBefore
        requestedLimit = limit
        return due
    }

    override fun applyStateChange(change: ApplicationStateChange): Boolean {
        applied = change
        return applyResult
    }

    override fun create(newApplication: NewRegistrationApplication) = error("Not used by automatic acceptance")

    override fun findPendingForWrpId(
        organizationInternalId: UUID,
        wrpId: String,
    ): List<RegistrationApplication> = error("Not used by automatic acceptance")

    override fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication? = error("Not used by automatic acceptance")
}

private class FakeJournal : EventJournal {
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
    ): List<AuditEntry> = error("Not used by automatic acceptance")
}

private class FakeUpdater(
    private val refuse: Boolean = false,
) : EntityRegisterUpdater {
    val recordId: UUID = UUID.randomUUID()
    var applied: RegistrationApplication? = null
    var acceptedBy: String? = null

    override fun apply(
        application: RegistrationApplication,
        acceptedAt: Instant,
        acceptedBy: String,
    ): AppliedAcceptance {
        if (refuse) throw ApplicationAcceptanceRefused(application.id, "test")
        applied = application
        this.acceptedBy = acceptedBy
        return AppliedAcceptance(recordId, RecordChange.PUBLISHED)
    }
}
