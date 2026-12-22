package dev.grnet.wrpregistration.application.code

import dev.grnet.wrpregistration.application.audit.AuditEntry
import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.audit.EventNotification
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.representative.NewRepresentativeIdentity
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CodeValidationServiceTest {
    private val now = Instant.parse("2026-11-01T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val organization =
        Organization(
            internalId = UUID.randomUUID(),
            organizationId = "org-acme",
            name = "ACME Greece",
            createdAt = now.minusSeconds(600),
            updatedAt = now.minusSeconds(600),
        )
    private val representative = representative()

    @Test
    fun `registration code verifies email, joins the Organization and notifies the other members`() {
        val fixture = fixture(code(ValidationCodeKind.REGISTRATION))

        val result =
            fixture.service.validate(
                ValidateCodeCommand(RAW_CODE),
            )

        assertEquals("org-acme", result.organizationId)
        assertEquals(
            representative.keycloakID,
            fixture.identityProvider.verifiedKeycloakId,
        )
        assertEquals(true, fixture.identityProvider.verifiedAccountEnabled)
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals(true, saved?.emailVerified)
        assertEquals(organization.internalId, saved?.orgInternalId)
        assertEquals(now, saved?.joinedAt)
        assertEquals(now, saved?.updatedAt)
        assertEquals(now, saved?.syncedAt)
        assertEquals("representative@example.com", fixture.resolvedEmail)
        assertEquals(
            listOf(
                "code.find",
                "representative.find",
                "organization.resolve",
                "identity.verify",
                "representative.save",
                "journal.record",
                "code.markUsed",
            ),
            fixture.events,
        )
        assertCodeLookupAndConsumption(fixture)

        val event = checkNotNull(fixture.journal.event)
        assertEquals("organization.member_joined", event.action)
        assertEquals(now, event.at)
        assertEquals(EventActor.Member(representative.internalID), event.actor)
        assertEquals(organization.internalId, event.organizationId)
        assertEquals(representative.internalID, event.representative)
        val notification = checkNotNull(fixture.journal.notification)
        assertEquals(representative.internalID, notification.excludeRecipient)
        assertNull(notification.onlyRecipient)
        assertEquals("New member: Maria Example joined ACME Greece", notification.subject)
        assertEquals(
            "Maria Example (representative@example.com) is now a member of ACME Greece in the WRP Register.",
            notification.body,
        )
    }

    @Test
    fun `representative registered before this change keeps their Organization`() {
        val joinedEarlier = now.minusSeconds(120)
        val fixture =
            fixture(
                pendingCode = code(ValidationCodeKind.REGISTRATION),
                representative = representative.copy(orgInternalId = organization.internalId, joinedAt = joinedEarlier),
            )

        val result = fixture.service.validate(ValidateCodeCommand(RAW_CODE))

        assertEquals("org-acme", result.organizationId)
        assertNull(fixture.resolvedEmail)
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals(organization.internalId, saved?.orgInternalId)
        assertEquals(joinedEarlier, saved?.joinedAt)
        assertEquals(organization.internalId, fixture.journal.event?.organizationId)
    }

    @Test
    fun `unlisted email domain changes nothing and keeps the code`() {
        val fixture =
            fixture(
                pendingCode = code(ValidationCodeKind.REGISTRATION),
                organizationResolver = RegistrationOrganizationResolver { throw RegistrationOrganizationUnavailable() },
            )

        assertFailsWith<RegistrationOrganizationUnavailable> {
            fixture.service.validate(ValidateCodeCommand(RAW_CODE))
        }

        assertEquals(listOf("code.find", "representative.find"), fixture.events)
        assertNull(fixture.identityProvider.verifiedKeycloakId)
        assertNull(fixture.representativeRepository.savedRepresentative)
        assertNull(fixture.journal.event)
        assertNull(fixture.codeRepository.markedCodeId)
    }

    @Test
    fun `registration code does not enable a deactivated representative`() {
        val deactivated = representative.copy(active = false)
        val fixture =
            fixture(
                pendingCode = code(ValidationCodeKind.REGISTRATION),
                representative = deactivated,
            )

        fixture.service.validate(ValidateCodeCommand(RAW_CODE))

        assertEquals(
            deactivated.keycloakID,
            fixture.identityProvider.verifiedKeycloakId,
        )
        assertEquals(false, fixture.identityProvider.verifiedAccountEnabled)
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals(true, saved?.emailVerified)
        assertEquals(false, saved?.active)
    }

    @Test
    fun `blank code is rejected before repository access`() {
        val fixture = fixture(null)

        assertFailsWith<InvalidValidationCode> {
            fixture.service.validate(ValidateCodeCommand(" "))
        }

        assertTrue(fixture.events.isEmpty())
    }

    @Test
    fun `unknown code is rejected after hashed lookup`() {
        val fixture = fixture(null)

        assertFailsWith<InvalidValidationCode> {
            fixture.service.validate(ValidateCodeCommand(RAW_CODE))
        }

        assertEquals(listOf("code.find"), fixture.events)
        assertEquals(SHA256_HEX, fixture.codeRepository.requestedHashHex)
        assertEquals(now, fixture.codeRepository.requestedValidatedAt)
        assertNull(fixture.codeRepository.markedCodeId)
    }

    @Test
    fun `code referencing missing representative is an invariant failure`() {
        val fixture =
            fixture(
                pendingCode = code(ValidationCodeKind.REGISTRATION),
                representative = null,
            )

        assertFailsWith<IllegalStateException> {
            fixture.service.validate(ValidateCodeCommand(RAW_CODE))
        }

        assertEquals(
            listOf("code.find", "representative.find"),
            fixture.events,
        )
        assertNull(fixture.codeRepository.markedCodeId)
    }

    @Test
    fun `validation fails when locked code cannot be marked used`() {
        val fixture =
            fixture(
                pendingCode = code(ValidationCodeKind.REGISTRATION),
                markUsedResult = false,
            )

        assertFailsWith<IllegalStateException> {
            fixture.service.validate(ValidateCodeCommand(RAW_CODE))
        }

        assertFalse(fixture.codeRepository.markUsedResult)
        assertEquals(fixture.codeRepository.pendingCode?.id, fixture.codeRepository.markedCodeId)
        assertEquals(now, fixture.codeRepository.markedUsedAt)
    }

    private fun assertCodeLookupAndConsumption(fixture: Fixture) {
        assertEquals(SHA256_HEX, fixture.codeRepository.requestedHashHex)
        assertEquals(now, fixture.codeRepository.requestedValidatedAt)
        assertEquals(
            fixture.codeRepository.pendingCode?.id,
            fixture.codeRepository.markedCodeId,
        )
        assertEquals(now, fixture.codeRepository.markedUsedAt)
    }

    private fun fixture(
        pendingCode: PendingValidationCode?,
        representative: Representative? = this.representative,
        markUsedResult: Boolean = true,
        organizationResolver: RegistrationOrganizationResolver? = null,
    ): Fixture {
        val events = mutableListOf<String>()
        var resolvedEmail: String? = null
        val resolver =
            organizationResolver ?: RegistrationOrganizationResolver { email ->
                events += "organization.resolve"
                resolvedEmail = email
                organization.internalId
            }
        val journal = FakeEventJournal(events)
        val codeRepository =
            FakeValidationCodeRepository(
                pendingCode = pendingCode,
                markUsedResult = markUsedResult,
                events = events,
            )
        val representativeRepository =
            FakeRepresentativeRepository(
                representative = representative,
                events = events,
            )
        val identityProvider = FakeRepresentativeIdentityProvider(events)
        return Fixture(
            service =
                CodeValidationService(
                    validationCodeRepository = codeRepository,
                    representativeRepository = representativeRepository,
                    representativeIdentityProvider = identityProvider,
                    organizationRepository = FakeOrganizationRepository(organization),
                    organizationResolver = resolver,
                    eventJournal = journal,
                    clock = clock,
                ),
            codeRepository = codeRepository,
            representativeRepository = representativeRepository,
            identityProvider = identityProvider,
            journal = journal,
            events = events,
            resolvedEmailOf = { resolvedEmail },
        )
    }

    private fun code(kind: ValidationCodeKind): PendingValidationCode =
        PendingValidationCode(
            id = UUID.randomUUID(),
            kind = kind,
            representativeInternalId = representative.internalID,
            createdAt = now.minusSeconds(60),
            expiresAt = now.plusSeconds(60),
        )

    private fun representative(): Representative =
        Representative(
            internalID = UUID.randomUUID(),
            keycloakID = UUID.randomUUID(),
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = now.minusSeconds(120),
            updatedAt = now.minusSeconds(120),
            syncedAt = now.minusSeconds(120),
        )

    private data class Fixture(
        val service: CodeValidationService,
        val codeRepository: FakeValidationCodeRepository,
        val representativeRepository: FakeRepresentativeRepository,
        val identityProvider: FakeRepresentativeIdentityProvider,
        val journal: FakeEventJournal,
        val events: List<String>,
        private val resolvedEmailOf: () -> String?,
    ) {
        val resolvedEmail: String? get() = resolvedEmailOf()
    }

    private companion object {
        const val RAW_CODE = "secret-code"
        const val SHA256_HEX =
            "8c198a645237d0e4f01b5597eca3898ee155d1b48021eaff590ad5eca38542f3"
    }
}

private class FakeValidationCodeRepository(
    val pendingCode: PendingValidationCode?,
    val markUsedResult: Boolean,
    private val events: MutableList<String>,
) : ValidationCodeRepository {
    var requestedHashHex: String? = null
        private set
    var requestedValidatedAt: Instant? = null
        private set
    var markedCodeId: UUID? = null
        private set
    var markedUsedAt: Instant? = null
        private set

    override fun createRegistration(code: NewRegistrationValidationCode): Unit = error("Not used by code validation")

    override fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode? {
        events += "code.find"
        requestedHashHex = codeHashHex
        requestedValidatedAt = validatedAt
        return pendingCode
    }

    override fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean {
        events += "code.markUsed"
        markedCodeId = codeId
        markedUsedAt = usedAt
        return markUsedResult
    }
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
    private val events: MutableList<String>,
) : RepresentativeRepository {
    var savedRepresentative: Representative? = null
        private set

    override fun existsByEmail(email: String): Boolean = error("Not used by code validation")

    override fun findByEmail(email: String): Representative? = error("Not used by code validation")

    override fun findByKeycloakId(keycloakId: UUID): Representative? = error("Not used by code validation")

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = error("Not used by code validation")

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? {
        events += "representative.find"
        return representative?.takeIf { it.internalID == internalId }
    }

    override fun save(representative: Representative) {
        events += "representative.save"
        savedRepresentative = representative
    }
}

private class FakeRepresentativeIdentityProvider(
    private val events: MutableList<String>,
) : RepresentativeIdentityProvider {
    var verifiedKeycloakId: UUID? = null
        private set
    var verifiedAccountEnabled: Boolean? = null
        private set

    override fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID = error("Not used by code validation")

    override fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    ): Unit = error("Not used by code validation")

    override fun findLeftOverUnverifiedRepresentative(email: String): UUID? = error("Not used by code validation")

    override fun deleteUnverifiedRepresentative(representativeKeycloakId: UUID): Unit = error("Not used by code validation")

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ) {
        events += "identity.verify"
        verifiedKeycloakId = representativeKeycloakId
        verifiedAccountEnabled = accountEnabled
    }
}

private class FakeOrganizationRepository(
    private val organization: Organization,
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean = error("Not used by code validation")

    override fun findByInternalId(internalId: UUID): Organization? = organization.takeIf { it.internalId == internalId }

    override fun findEmailDomains(internalId: UUID): List<String> = error("Not used by code validation")

    override fun save(organization: Organization) = error("Not used by code validation")
}

private class FakeEventJournal(
    private val events: MutableList<String>,
) : EventJournal {
    var event: AuditEvent? = null
        private set
    var notification: EventNotification? = null
        private set

    override fun record(
        event: AuditEvent,
        notification: EventNotification?,
    ): Long {
        events += "journal.record"
        this.event = event
        this.notification = notification
        return 1
    }

    override fun list(
        organizationId: UUID?,
        beforeId: Long?,
        limit: Int,
    ): List<AuditEntry> = error("Not used by code validation")
}
