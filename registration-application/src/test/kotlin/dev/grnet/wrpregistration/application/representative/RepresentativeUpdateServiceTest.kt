package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.application.code.GeneratedValidationCode
import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.PendingEmailChange
import dev.grnet.wrpregistration.application.code.PendingValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RepresentativeUpdateServiceTest {
    private val now = Instant.parse("2026-11-02T11:00:00Z")
    private val keycloakId = UUID.randomUUID()
    private val representativeId = UUID.randomUUID()
    private val codeId = UUID.randomUUID()

    @Test
    fun `updates names in Keycloak and persistence`() {
        val fixture = fixture()

        val result =
            fixture.service.update(
                UpdateRepresentativeCommand(
                    representativeKeycloakId = keycloakId,
                    firstName = RepresentativeFieldUpdate.Set("Maria Updated"),
                ),
            )

        assertEquals("Maria Updated", result.firstName)
        assertEquals("Example", result.lastName)
        assertEquals(now, result.updatedAt)
        assertEquals(
            Triple(keycloakId, "Maria Updated", "Example"),
            fixture.identity.changedNames,
        )
        assertEquals(result, fixture.representatives.saved)
        assertNull(fixture.codes.emailChange)
        assertNull(fixture.delivery.emailChange)
    }

    @Test
    fun `issues an email change code without replacing current email`() {
        val fixture = fixture()

        val result =
            fixture.service.update(
                UpdateRepresentativeCommand(
                    representativeKeycloakId = keycloakId,
                    email = RepresentativeFieldUpdate.Set("new@example.com"),
                ),
            )

        assertEquals("maria@example.com", result.email)
        assertNull(fixture.representatives.saved)
        assertEquals(
            NewEmailChangeValidationCode(
                id = codeId,
                representativeInternalId = representativeId,
                newEmail = "new@example.com",
                codeHashHex = "ab".repeat(32),
                createdAt = now,
                expiresAt = now.plusSeconds(172800),
            ),
            fixture.codes.emailChange,
        )
        assertEquals(
            "new@example.com" to "raw-code",
            fixture.delivery.emailChange,
        )
    }

    @Test
    fun `duplicate new email stops before code generation or delivery`() {
        val fixture = fixture(emailExists = true)

        val failure =
            assertFailsWith<RepresentativeEmailAlreadyExists> {
                fixture.service.update(
                    UpdateRepresentativeCommand(
                        representativeKeycloakId = keycloakId,
                        email = RepresentativeFieldUpdate.Set("new@example.com"),
                    ),
                )
            }

        assertEquals("new@example.com", failure.email)
        assertNull(fixture.codes.emailChange)
        assertNull(fixture.delivery.emailChange)
        assertNull(fixture.identity.changedNames)
    }

    private fun fixture(emailExists: Boolean = false): Fixture {
        val representatives =
            FakeRepresentatives(
                representative = representative(),
                emailExists = emailExists,
            )
        val codes = FakeCodes()
        val delivery = FakeDelivery()
        val identity = FakeIdentity()

        return Fixture(
            service =
                RepresentativeUpdateService(
                    representativeRepository = representatives,
                    representativeIdentityProvider = identity,
                    validationCodeGenerator = FakeGenerator(),
                    validationCodeRepository = codes,
                    validationCodeDelivery = delivery,
                    clock = Clock.fixed(now, ZoneOffset.UTC),
                    idGenerator = { codeId },
                ),
            representatives = representatives,
            identity = identity,
            codes = codes,
            delivery = delivery,
        )
    }

    private fun representative(): Representative =
        Representative(
            internalID = representativeId,
            keycloakID = keycloakId,
            email = "maria@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = now.minusSeconds(60),
            updatedAt = now.minusSeconds(60),
            syncedAt = now.minusSeconds(60),
        )

    private data class Fixture(
        val service: RepresentativeUpdateService,
        val representatives: FakeRepresentatives,
        val identity: FakeIdentity,
        val codes: FakeCodes,
        val delivery: FakeDelivery,
    )
}

private class FakeRepresentatives(
    private val representative: Representative,
    private val emailExists: Boolean,
) : RepresentativeRepository {
    var saved: Representative? = null

    override fun existsByEmail(email: String): Boolean = emailExists

    override fun findByEmail(email: String): Representative? = error("Not used")

    override fun findByKeycloakId(keycloakId: UUID): Representative? = representative

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = error("Not used")

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? = error("Not used")

    override fun save(representative: Representative) {
        saved = representative
    }
}

private class FakeIdentity : RepresentativeIdentityProvider {
    var changedNames: Triple<UUID, String, String>? = null

    override fun createUnverifiedRepresentative(identity: NewRepresentativeIdentity): UUID = error("Not used")

    override fun replaceUnverifiedRepresentative(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
        password: String,
    ) = error("Not used")

    override fun verifyEmail(
        representativeKeycloakId: UUID,
        accountEnabled: Boolean,
    ) = error("Not used")

    override fun changeNames(
        representativeKeycloakId: UUID,
        firstName: String,
        lastName: String,
    ) {
        changedNames = Triple(representativeKeycloakId, firstName, lastName)
    }

    override fun changeVerifiedEmail(
        representativeKeycloakId: UUID,
        newEmail: String,
    ) = error("Not used")
}

private class FakeGenerator : ValidationCodeGenerator {
    override fun generate() = GeneratedValidationCode("raw-code", "ab".repeat(32))
}

private class FakeCodes : ValidationCodeRepository {
    var emailChange: NewEmailChangeValidationCode? = null

    override fun createRegistration(code: NewRegistrationValidationCode) = error("Not used")

    override fun replaceEmailChange(code: NewEmailChangeValidationCode) {
        emailChange = code
    }

    override fun createInvitation(code: dev.grnet.wrpregistration.application.code.NewInvitationValidationCode) = error("Not used")

    override fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: Instant,
    ): PendingEmailChange? = error("Not used")

    override fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode? = error("Not used")

    override fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean = error("Not used")
}

private class FakeDelivery : ValidationCodeDelivery {
    var emailChange: Pair<String, String>? = null

    override fun sendRegistrationCode(
        email: String,
        rawCode: String,
    ) = error("Not used")

    override fun sendEmailChangeCode(
        email: String,
        rawCode: String,
    ) {
        emailChange = email to rawCode
    }

    override fun sendInvitationCode(
        email: String,
        rawCode: String,
    ) = error("Not used")
}
