package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.application.code.GeneratedValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.PendingValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.ArrayDeque
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class RepresentativeRegistrationServiceTest {
    private val registeredAt =
        Instant.parse("2026-11-01T10:00:00Z")
    private val representativeInternalId = UUID.randomUUID()
    private val validationCodeId = UUID.randomUUID()
    private val keycloakId = UUID.randomUUID()
    private val listedOrganizationId = UUID.randomUUID()
    private val generatedCode =
        GeneratedValidationCode(
            value = "raw-registration-code",
            hashHex = "ab".repeat(32),
        )

    @Test
    fun `registers an unverified representative and delivers the raw code`() {
        val fixture = fixture()

        fixture.service.register(command())

        assertEquals(
            listOf(
                "representative.findByEmail",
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
    fun `registration checks the email domain but joins no Organization yet`() {
        var resolvedEmail: String? = null
        val fixture =
            fixture(
                organizationResolver =
                    RegistrationOrganizationResolver { email ->
                        resolvedEmail = email
                        listedOrganizationId
                    },
            )
        fixture.service.register(command())
        val saved = checkNotNull(fixture.representativeRepository.saved)
        assertEquals("maria@example.com", resolvedEmail)
        assertNull(saved.orgInternalId)
        assertNull(saved.joinedAt)
        assertFalse(saved.emailVerified)
    }

    @Test
    fun unknownDomainStopsBeforeKeycloak() {
        val fixture =
            fixture(
                organizationResolver =
                    RegistrationOrganizationResolver {
                        throw RegistrationOrganizationUnavailable()
                    },
            )
        assertFailsWith<RegistrationOrganizationUnavailable> {
            fixture.service.register(command())
        }
        assertEquals(listOf("representative.findByEmail"), fixture.events)
        assertNull(fixture.representativeRepository.saved)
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
                "representative.findByEmail",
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
    fun `deletes the new identity when the code cannot be emailed`() {
        val deliveryFailure = ValidationCodeDeliveryFailure(IllegalStateException("mail server down"))
        val fixture = fixture(deliveryFailure = deliveryFailure)

        val failure =
            assertFailsWith<ValidationCodeDeliveryFailure> {
                fixture.service.register(command())
            }

        assertSame(deliveryFailure, failure)
        assertEquals(
            listOf(
                "representative.findByEmail",
                "identity.create",
                "code.generate",
                "representative.save",
                "code.save",
                "code.deliver",
                "identity.delete",
            ),
            fixture.events,
        )
        assertEquals(keycloakId, fixture.identityProvider.deleted)
    }

    @Test
    fun `keeps the original failure when deleting the new identity also fails`() {
        val deliveryFailure = ValidationCodeDeliveryFailure(IllegalStateException("mail server down"))
        val deleteFailure = IllegalStateException("Keycloak down")
        val fixture =
            fixture(
                deliveryFailure = deliveryFailure,
                identityDeleteFailure = deleteFailure,
            )

        val failure =
            assertFailsWith<ValidationCodeDeliveryFailure> {
                fixture.service.register(command())
            }

        assertSame(deliveryFailure, failure)
        assertContentEquals(arrayOf<Throwable>(deleteFailure), failure.suppressed)
    }

    @Test
    fun `failed email on re-registration keeps the existing identity`() {
        val fixture =
            fixture(
                existing = existingRepresentative(emailVerified = false),
                deliveryFailure = ValidationCodeDeliveryFailure(IllegalStateException("mail server down")),
            )

        assertFailsWith<ValidationCodeDeliveryFailure> {
            fixture.service.register(command())
        }

        assertFalse("identity.delete" in fixture.events)
        assertNull(fixture.identityProvider.deleted)
    }

    @Test
    fun `reuses an identity left over by an earlier failed registration`() {
        val leftOverKeycloakId = UUID.randomUUID()
        val fixture =
            fixture(
                identityFailure = RepresentativeEmailAlreadyExists("maria@example.com"),
                leftOverKeycloakId = leftOverKeycloakId,
            )

        fixture.service.register(command())

        assertEquals(
            listOf(
                "representative.findByEmail",
                "identity.create",
                "identity.findLeftOver",
                "identity.replace",
                "code.generate",
                "representative.save",
                "code.save",
                "code.deliver",
            ),
            fixture.events,
        )
        assertEquals("maria@example.com", fixture.identityProvider.leftOverLookup)
        val replaced = fixture.identityProvider.replaced
        assertEquals(leftOverKeycloakId, replaced?.keycloakId)
        assertEquals("Maria", replaced?.firstName)
        assertEquals("Example", replaced?.lastName)
        assertEquals("secret-password", replaced?.password)
        assertEquals(leftOverKeycloakId, fixture.representativeRepository.saved?.keycloakID)
        assertEquals("maria@example.com", fixture.delivery.email)
    }

    @Test
    fun `identity conflict without a left-over identity is reported`() {
        val fixture =
            fixture(
                identityFailure = RepresentativeEmailAlreadyExists("maria@example.com"),
            )

        assertFailsWith<RepresentativeEmailAlreadyExists> {
            fixture.service.register(command())
        }

        assertEquals(
            listOf(
                "representative.findByEmail",
                "identity.create",
                "identity.findLeftOver",
            ),
            fixture.events,
        )
        assertNull(fixture.identityProvider.replaced)
        assertNull(fixture.representativeRepository.saved)
        assertNull(fixture.delivery.email)
    }

    @Test
    fun `failed email keeps a reused left-over identity for the next attempt`() {
        val fixture =
            fixture(
                identityFailure = RepresentativeEmailAlreadyExists("maria@example.com"),
                leftOverKeycloakId = UUID.randomUUID(),
                deliveryFailure = ValidationCodeDeliveryFailure(IllegalStateException("mail server down")),
            )

        assertFailsWith<ValidationCodeDeliveryFailure> {
            fixture.service.register(command())
        }

        assertFalse("identity.delete" in fixture.events)
        assertNull(fixture.identityProvider.deleted)
    }

    @Test
    fun `verified email stops registration before external effects`() {
        val fixture = fixture(existing = existingRepresentative(emailVerified = true))

        val failure =
            assertFailsWith<RepresentativeEmailAlreadyExists> {
                fixture.service.register(command())
            }

        assertEquals("maria@example.com", failure.email)
        assertEquals(
            listOf("representative.findByEmail"),
            fixture.events,
        )
        assertNull(fixture.identityProvider.createdIdentity)
        assertNull(fixture.representativeRepository.saved)
        assertNull(fixture.codeRepository.created)
        assertNull(fixture.delivery.email)
    }

    @Test
    fun `unverified email is registered again with a new code`() {
        val existing = existingRepresentative(emailVerified = false)
        val fixture = fixture(existing = existing)

        fixture.service.register(
            command(
                firstName = "Maria-New",
                lastName = "Example-New",
                password = "new-secret-password",
            ),
        )

        assertEquals(
            listOf(
                "representative.findByEmail",
                "representative.findForUpdate",
                "identity.replace",
                "code.generate",
                "representative.save",
                "code.save",
                "code.deliver",
            ),
            fixture.events,
        )

        val replaced = fixture.identityProvider.replaced
        assertEquals(existing.keycloakID, replaced?.keycloakId)
        assertEquals("Maria-New", replaced?.firstName)
        assertEquals("Example-New", replaced?.lastName)
        assertEquals("new-secret-password", replaced?.password)
        assertNull(fixture.identityProvider.createdIdentity)

        val representative = fixture.representativeRepository.saved
        assertEquals(existing.internalID, representative?.internalID)
        assertEquals(existing.keycloakID, representative?.keycloakID)
        assertEquals("Maria-New", representative?.firstName)
        assertEquals("Example-New", representative?.lastName)
        assertEquals(existing.createdAt, representative?.createdAt)
        assertEquals(registeredAt, representative?.updatedAt)
        assertEquals(false, representative?.emailVerified)
        assertNull(representative?.orgInternalId)

        val storedCode = fixture.codeRepository.created
        // Re-registration creates no new Representative, so the code
        // takes the first generated id.
        assertEquals(representativeInternalId, storedCode?.id)
        assertEquals(existing.internalID, storedCode?.representativeInternalId)
        assertEquals(generatedCode.hashHex, storedCode?.codeHashHex)
        assertEquals(registeredAt, storedCode?.createdAt)
        assertEquals(
            registeredAt.plusSeconds(2 * 24 * 60 * 60),
            storedCode?.expiresAt,
        )

        assertEquals("maria@example.com", fixture.delivery.email)
        assertEquals(generatedCode.value, fixture.delivery.rawCode)
    }

    @Test
    fun `email verified concurrently stops the re-registration`() {
        val fixture =
            fixture(
                existing = existingRepresentative(emailVerified = false),
                lockedEmailVerified = true,
            )

        assertFailsWith<RepresentativeEmailAlreadyExists> {
            fixture.service.register(command())
        }

        assertEquals(
            listOf(
                "representative.findByEmail",
                "representative.findForUpdate",
            ),
            fixture.events,
        )
        assertNull(fixture.identityProvider.replaced)
        assertNull(fixture.representativeRepository.saved)
        assertNull(fixture.codeRepository.created)
        assertNull(fixture.delivery.email)
    }

    private fun existingRepresentative(emailVerified: Boolean): Representative =
        Representative(
            internalID = UUID.randomUUID(),
            keycloakID = UUID.randomUUID(),
            email = "maria@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = registeredAt.minusSeconds(3600),
            updatedAt = registeredAt.minusSeconds(3600),
            syncedAt = registeredAt.minusSeconds(3600),
            emailVerified = emailVerified,
        )

    private fun fixture(
        identityFailure: RuntimeException? = null,
        identityDeleteFailure: RuntimeException? = null,
        deliveryFailure: RuntimeException? = null,
        leftOverKeycloakId: UUID? = null,
        existing: Representative? = null,
        lockedEmailVerified: Boolean? = null,
        organizationResolver: RegistrationOrganizationResolver =
            RegistrationOrganizationResolver { listedOrganizationId },
    ): Fixture {
        val events = mutableListOf<String>()
        val representativeRepository =
            FakeRepresentativeRepository(
                existing = existing,
                lockedEmailVerified = lockedEmailVerified,
                events = events,
            )
        val identityProvider =
            FakeRepresentativeIdentityProvider(
                keycloakId = keycloakId,
                failure = identityFailure,
                deleteFailure = identityDeleteFailure,
                leftOverKeycloakId = leftOverKeycloakId,
                events = events,
            )
        val generator =
            FakeValidationCodeGenerator(
                generatedCode = generatedCode,
                events = events,
            )
        val codeRepository = FakeValidationCodeRepository(events)
        val delivery = FakeValidationCodeDelivery(deliveryFailure, events)
        val ids =
            ArrayDeque(
                listOf(
                    representativeInternalId,
                    validationCodeId,
                ),
            )

        return Fixture(
            service =
                RepresentativeRegistrationService(
                    representativeRepository = representativeRepository,
                    representativeIdentityProvider = identityProvider,
                    validationCodeGenerator = generator,
                    validationCodeRepository = codeRepository,
                    validationCodeDelivery = delivery,
                    clock = Clock.fixed(registeredAt, ZoneOffset.UTC),
                    idGenerator = ids::removeFirst,
                    organizationResolver = organizationResolver,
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
    private val existing: Representative?,
    private val lockedEmailVerified: Boolean?,
    private val events: MutableList<String>,
) : RepresentativeRepository {
    var saved: Representative? = null
        private set

    override fun existsByEmail(email: String): Boolean = error("Not used by registration")

    override fun findByEmail(email: String): Representative? {
        events += "representative.findByEmail"
        return existing?.takeIf { it.email.equals(email, ignoreCase = true) }
    }

    override fun findByKeycloakId(keycloakId: UUID): Representative? = error("Not used by registration")

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = error("Not used by registration")

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? {
        events += "representative.findForUpdate"
        val current = existing?.takeIf { it.internalID == internalId }
        return lockedEmailVerified
            ?.let { current?.copy(emailVerified = it) }
            ?: current
    }

    override fun save(representative: Representative) {
        events += "representative.save"
        saved = representative
    }
}

private class FakeRepresentativeIdentityProvider(
    private val keycloakId: UUID,
    private val failure: RuntimeException?,
    private val deleteFailure: RuntimeException?,
    private val leftOverKeycloakId: UUID?,
    private val events: MutableList<String>,
) : RepresentativeIdentityProvider {
    var createdIdentity: NewRepresentativeIdentity? = null
        private set

    override fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID {
        events += "identity.create"
        failure?.let { throw it }
        createdIdentity = identity
        return keycloakId
    }

    var replaced: ReplacedIdentity? = null
        private set

    override fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    ) {
        events += "identity.replace"
        replaced =
            ReplacedIdentity(
                keycloakId = representativeKeycloakId,
                firstName = firstName,
                lastName = lastName,
                password = password,
            )
    }

    var leftOverLookup: String? = null
        private set

    override fun findLeftOverUnverifiedRepresentative(email: String): UUID? {
        events += "identity.findLeftOver"
        leftOverLookup = email
        return leftOverKeycloakId
    }

    var deleted: UUID? = null
        private set

    override fun deleteUnverifiedRepresentative(representativeKeycloakId: UUID) {
        events += "identity.delete"
        deleteFailure?.let { throw it }
        deleted = representativeKeycloakId
    }

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ): Unit = error("Not used by registration")
}

private data class ReplacedIdentity(
    val keycloakId: UUID,
    val firstName: String,
    val lastName: String,
    val password: String,
)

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

    override fun createRegistration(code: NewRegistrationValidationCode) {
        events += "code.save"
        created = code
    }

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
    private val failure: RuntimeException?,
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
        failure?.let { throw it }
        this.email = email
        this.rawCode = rawCode
    }
}
