package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.application.code.GeneratedValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.PendingEmailChange
import dev.grnet.wrpregistration.application.code.PendingValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.ArrayDeque
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class RepresentativeRegistrationServiceTest {

    private val registeredAt =
        Instant.parse("2026-11-01T10:00:00Z")
    private val representativeInternalId = UUID.randomUUID()
    private val validationCodeId = UUID.randomUUID()
    private val keycloakId = UUID.randomUUID()
    private val generatedCode = GeneratedValidationCode(
        value = "raw-registration-code",
        hashHex = "ab".repeat(32),
    )

    @Test
    fun `registers an unverified representative and delivers the raw code`() {
        val fixture = fixture()

        fixture.service.register(command())

        assertEquals(
            listOf(
                "representative.existsByEmail",
                "identity.create",
                "code.generate",
                "representative.save",
                "code.save",
                "code.deliver",
            ),
            fixture.events,
        )

        val identity = fixture.identityProvider.createdIdentity
        assertEquals("maria@example.com", identity?.email)
        assertEquals("Maria", identity?.firstName)
        assertEquals("Example", identity?.lastName)
        assertEquals("secret-password", identity?.password)

        val representative = fixture.representativeRepository.saved
        assertEquals(representativeInternalId, representative?.internalID)
        assertEquals(keycloakId, representative?.keycloakID)
        assertEquals("maria@example.com", representative?.email)
        assertEquals("Maria", representative?.firstName)
        assertEquals("Example", representative?.lastName)
        assertEquals(registeredAt, representative?.createdAt)
        assertEquals(registeredAt, representative?.updatedAt)
        assertEquals(registeredAt, representative?.syncedAt)
        assertEquals(false, representative?.emailVerified)
        assertEquals(true, representative?.active)
        assertNull(representative?.orgInternalId)
        assertNull(representative?.joinedAt)

        val storedCode = fixture.codeRepository.created
        assertEquals(validationCodeId, storedCode?.id)
        assertEquals(
            representativeInternalId,
            storedCode?.representativeInternalId,
        )
        assertEquals(generatedCode.hashHex, storedCode?.codeHashHex)
        assertEquals(registeredAt, storedCode?.createdAt)
        assertEquals(
            registeredAt.plusSeconds(2 * 24 * 60 * 60),
            storedCode?.expiresAt,
        )

        assertEquals(
            "maria@example.com",
            fixture.delivery.email,
        )
        assertEquals(generatedCode.value, fixture.delivery.rawCode)
        assertFalse(fixture.delivery.rawCode == storedCode?.codeHashHex)
    }

    @Test
    fun `registration command rejects blank required values`() {
        listOf(
            { command(email = " ") },
            { command(firstName = " ") },
            { command(lastName = " ") },
            { command(password = " ") },
        ).forEach { commandFactory ->
            assertFailsWith<IllegalArgumentException> {
                commandFactory()
            }
        }
    }

    @Test
    fun `registration command redacts its password`() {
        val command = command()

        assertFalse(command.toString().contains("secret-password"))
        assertEquals(
            "RegisterRepresentativeCommand(" +
                "email=maria@example.com, " +
                "firstName=Maria, " +
                "lastName=Example, " +
                "password=[REDACTED])",
            command.toString(),
        )
    }

    @Test
    fun `stops when identity creation fails`() {
        val fixture = fixture(identityFailure = IllegalStateException("failed"))

        assertFailsWith<IllegalStateException> {
            fixture.service.register(command())
        }

        assertEquals(
            listOf(
                "representative.existsByEmail",
                "identity.create",
            ),
            fixture.events,
        )
        assertNull(fixture.representativeRepository.saved)
        assertNull(fixture.codeRepository.created)
        assertNull(fixture.delivery.email)
        assertNull(fixture.delivery.rawCode)
    }

    @Test
    fun `existing email stops registration before external effects`() {
        val fixture = fixture(existingEmail = true)

        val failure = assertFailsWith<RepresentativeEmailAlreadyExists> {
            fixture.service.register(command())
        }

        assertEquals("maria@example.com", failure.email)
        assertEquals(
            listOf("representative.existsByEmail"),
            fixture.events,
        )
        assertNull(fixture.identityProvider.createdIdentity)
        assertNull(fixture.representativeRepository.saved)
        assertNull(fixture.codeRepository.created)
        assertNull(fixture.delivery.email)
    }

    private fun fixture(
        identityFailure: RuntimeException? = null,
        existingEmail: Boolean = false,
    ): Fixture {
        val events = mutableListOf<String>()
        val representativeRepository =
            FakeRepresentativeRepository(
                existingEmail = existingEmail,
                events = events,
            )
        val identityProvider = FakeRepresentativeIdentityProvider(
            keycloakId = keycloakId,
            failure = identityFailure,
            events = events,
        )
        val generator = FakeValidationCodeGenerator(
            generatedCode = generatedCode,
            events = events,
        )
        val codeRepository = FakeValidationCodeRepository(events)
        val delivery = FakeValidationCodeDelivery(events)
        val ids = ArrayDeque(
            listOf(
                representativeInternalId,
                validationCodeId,
            ),
        )

        return Fixture(
            service = RepresentativeRegistrationService(
                representativeRepository = representativeRepository,
                representativeIdentityProvider = identityProvider,
                validationCodeGenerator = generator,
                validationCodeRepository = codeRepository,
                validationCodeDelivery = delivery,
                clock = Clock.fixed(registeredAt, ZoneOffset.UTC),
                idGenerator = ids::removeFirst,
            ),
            representativeRepository = representativeRepository,
            identityProvider = identityProvider,
            codeRepository = codeRepository,
            delivery = delivery,
            events = events,
        )
    }

    private fun command(
        email: String = "maria@example.com",
        firstName: String = "Maria",
        lastName: String = "Example",
        password: String = "secret-password",
    ): RegisterRepresentativeCommand =
        RegisterRepresentativeCommand(
            email = email,
            firstName = firstName,
            lastName = lastName,
            password = password,
        )

    private data class Fixture(
        val service: RepresentativeRegistrationService,
        val representativeRepository: FakeRepresentativeRepository,
        val identityProvider: FakeRepresentativeIdentityProvider,
        val codeRepository: FakeValidationCodeRepository,
        val delivery: FakeValidationCodeDelivery,
        val events: List<String>,
    )
}

private class FakeRepresentativeRepository(
    private val existingEmail: Boolean,
    private val events: MutableList<String>,
) : RepresentativeRepository {

    var saved: Representative? = null
        private set

    override fun existsByEmail(
        email: String,
    ): Boolean {
        events += "representative.existsByEmail"
        return existingEmail
    }

    override fun findByEmail(email: String): Representative? = error("Not used by registration")

    override fun findByKeycloakId(
        keycloakId: UUID,
    ): Representative? = error("Not used by registration")

    override fun findRepresentativesByOrganizationId(
        orgInternalId: UUID,
    ): List<Representative> = error("Not used by registration")

    override fun findByInternalIdForUpdate(
        internalId: UUID,
    ): Representative? = error("Not used by registration")

    override fun save(
        representative: Representative,
    ) {
        events += "representative.save"
        saved = representative
    }
}

private class FakeRepresentativeIdentityProvider(
    private val keycloakId: UUID,
    private val failure: RuntimeException?,
    private val events: MutableList<String>,
) : RepresentativeIdentityProvider {

    var createdIdentity: NewRepresentativeIdentity? = null
        private set

    override fun createUnverifiedRepresentative(
        identity: NewRepresentativeIdentity,
    ): UUID {
        events += "identity.create"
        failure?.let { throw it }
        createdIdentity = identity
        return keycloakId
    }

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ): Unit = error("Not used by registration")

    override fun changeNames(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
    ): Unit = error("Not used by registration")

    override fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    ): Unit = error("Not used by registration")
}

private class FakeValidationCodeGenerator(
    private val generatedCode: GeneratedValidationCode,
    private val events: MutableList<String>,
) : ValidationCodeGenerator {

    override fun generate(): GeneratedValidationCode {
        events += "code.generate"
        return generatedCode
    }
}

private class FakeValidationCodeRepository(
    private val events: MutableList<String>,
) : ValidationCodeRepository {

    var created: NewRegistrationValidationCode? = null
        private set

    override fun createRegistration(
        code: NewRegistrationValidationCode,
    ) {
        events += "code.save"
        created = code
    }

    override fun replaceEmailChange(
        code: NewEmailChangeValidationCode,
    ): Unit = error("Not used by registration")

    override fun createInvitation(
        code: dev.grnet.wrpregistration.application.code.NewInvitationValidationCode,
    ): Unit = error("Not used by registration")

    override fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: Instant,
    ): PendingEmailChange? = error("Not used by registration")

    override fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode? = error("Not used by registration")

    override fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean = error("Not used by registration")
}

private class FakeValidationCodeDelivery(
    private val events: MutableList<String>,
) : ValidationCodeDelivery {

    var email: String? = null
        private set
    var rawCode: String? = null
        private set

    override fun sendRegistrationCode(
        email: String,
        rawCode: String,
    ) {
        events += "code.deliver"
        this.email = email
        this.rawCode = rawCode
    }

    override fun sendEmailChangeCode(
        email: String,
        rawCode: String,
    ): Unit = error("Not used by registration")

    override fun sendInvitationCode(
        email: String,
        rawCode: String,
    ): Unit = error("Not used by registration")
}
