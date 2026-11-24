package dev.grnet.wrpregistration.application.code

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.representative.NewRepresentativeIdentity
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative
import dev.grnet.wrpregistration.domain.representatives.RepresentativeAlreadyToOrganization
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
    private val representative = representative()

    @Test
    fun `registration code verifies email and is consumed`() {
        val fixture = fixture(code(ValidationCodeKind.REGISTRATION))

        val result =
            fixture.service.validate(
                ValidateCodeCommand(RAW_CODE),
            )

        assertEquals(ValidationCodeKind.REGISTRATION, result.kind)
        assertNull(result.organizationId)
        assertEquals(
            representative.keycloakID,
            fixture.identityProvider.verifiedKeycloakId,
        )
        assertEquals(true, fixture.identityProvider.verifiedAccountEnabled)
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals(true, saved?.emailVerified)
        assertEquals(now, saved?.updatedAt)
        assertEquals(now, saved?.syncedAt)
        assertEquals(
            listOf(
                "code.find",
                "representative.find",
                "identity.verify",
                "representative.save",
                "code.markUsed",
            ),
            fixture.events,
        )
        assertCodeLookupAndConsumption(fixture)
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
    fun `email change updates verified identity and database email`() {
        val fixture =
            fixture(
                code(
                    kind = ValidationCodeKind.EMAIL_CHANGE,
                    newEmail = "new@example.com",
                ),
            )

        val result =
            fixture.service.validate(
                ValidateCodeCommand(RAW_CODE),
            )

        assertEquals(ValidationCodeKind.EMAIL_CHANGE, result.kind)
        assertNull(result.organizationId)
        assertEquals(
            representative.keycloakID to "new@example.com",
            fixture.identityProvider.changedEmail,
        )
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals("new@example.com", saved?.email)
        assertEquals(true, saved?.emailVerified)
        assertEquals(now, saved?.updatedAt)
        assertEquals(now, saved?.syncedAt)
        assertEquals(
            listOf(
                "code.find",
                "representative.find",
                "identity.changeEmail",
                "representative.save",
                "code.markUsed",
            ),
            fixture.events,
        )
        assertCodeLookupAndConsumption(fixture)
    }

    @Test
    fun `invitation joins organization and returns public organization ID`() {
        val organization = organization()
        val fixture =
            fixture(
                pendingCode =
                    code(
                        kind = ValidationCodeKind.INVITATION,
                        organizationInternalId = organization.internalId,
                    ),
                organization = organization,
            )

        val result =
            fixture.service.validate(
                ValidateCodeCommand(RAW_CODE),
            )

        assertEquals(ValidationCodeKind.INVITATION, result.kind)
        assertEquals(organization.organizationId, result.organizationId)
        val saved = fixture.representativeRepository.savedRepresentative
        assertEquals(organization.internalId, saved?.orgInternalId)
        assertEquals(now, saved?.joinedAt)
        assertEquals(now, saved?.updatedAt)
        assertNull(fixture.identityProvider.verifiedKeycloakId)
        assertNull(fixture.identityProvider.changedEmail)
        assertEquals(
            listOf(
                "code.find",
                "representative.find",
                "organization.find",
                "representative.save",
                "code.markUsed",
            ),
            fixture.events,
        )
        assertCodeLookupAndConsumption(fixture)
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
    fun `invitation fails when representative already belongs to organization`() {
        val currentOrganizationId = UUID.randomUUID()
        val alreadyJoined =
            representative.joinOrganization(
                orgInternalId = currentOrganizationId,
                joinedAt = now.minusSeconds(60),
            )
        val invitedOrganization = organization()
        val fixture =
            fixture(
                pendingCode =
                    code(
                        kind = ValidationCodeKind.INVITATION,
                        organizationInternalId = invitedOrganization.internalId,
                    ),
                representative = alreadyJoined,
                organization = invitedOrganization,
            )

        assertFailsWith<RepresentativeAlreadyToOrganization> {
            fixture.service.validate(ValidateCodeCommand(RAW_CODE))
        }

        assertEquals(
            listOf(
                "code.find",
                "representative.find",
                "organization.find",
            ),
            fixture.events,
        )
        assertNull(fixture.representativeRepository.savedRepresentative)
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
        organization: Organization? = null,
        markUsedResult: Boolean = true,
    ): Fixture {
        val events = mutableListOf<String>()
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
        val organizationRepository =
            FakeOrganizationRepository(
                organization = organization,
                events = events,
            )
        return Fixture(
            service =
                CodeValidationService(
                    validationCodeRepository = codeRepository,
                    representativeRepository = representativeRepository,
                    representativeIdentityProvider = identityProvider,
                    organizationRepository = organizationRepository,
                    clock = clock,
                ),
            codeRepository = codeRepository,
            representativeRepository = representativeRepository,
            identityProvider = identityProvider,
            events = events,
        )
    }

    private fun code(
        kind: ValidationCodeKind,
        newEmail: String? = null,
        organizationInternalId: UUID? = null,
    ): PendingValidationCode =
        PendingValidationCode(
            id = UUID.randomUUID(),
            kind = kind,
            representativeInternalId = representative.internalID,
            newEmail = newEmail,
            organizationInternalId = organizationInternalId,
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

    private fun organization(): Organization =
        Organization(
            internalId = UUID.randomUUID(),
            organizationId = "org-acme",
            name = "ACME Greece",
            createdAt = now.minusSeconds(120),
            updatedAt = now.minusSeconds(120),
        )

    private data class Fixture(
        val service: CodeValidationService,
        val codeRepository: FakeValidationCodeRepository,
        val representativeRepository: FakeRepresentativeRepository,
        val identityProvider: FakeRepresentativeIdentityProvider,
        val events: List<String>,
    )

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

    override fun replaceEmailChange(code: NewEmailChangeValidationCode): Unit = error("Not used by code validation")

    override fun createInvitation(code: dev.grnet.wrpregistration.application.code.NewInvitationValidationCode): Unit =
        error("Not used by code validation")

    override fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: Instant,
    ): PendingEmailChange? = error("Not used by code validation")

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
    var changedEmail: Pair<UUID, String>? = null
        private set

    override fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID = error("Not used by code validation")

    override fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    ): Unit = error("Not used by code validation")

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ) {
        events += "identity.verify"
        verifiedKeycloakId = representativeKeycloakId
        verifiedAccountEnabled = accountEnabled
    }

    override fun changeNames(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
    ): Unit = error("Not used by code validation")

    override fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    ) {
        events += "identity.changeEmail"
        changedEmail = representativeKeycloakId to newEmail
    }
}

private class FakeOrganizationRepository(
    private val organization: Organization?,
    private val events: MutableList<String>,
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean = error("Not used by code validation")

    override fun findByInternalId(internalId: UUID): Organization? {
        events += "organization.find"
        return organization?.takeIf { it.internalId == internalId }
    }

    override fun save(organization: Organization) = error("Not used by code validation")
}
