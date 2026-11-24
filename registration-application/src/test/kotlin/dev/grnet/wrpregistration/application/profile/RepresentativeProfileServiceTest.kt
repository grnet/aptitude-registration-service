package dev.grnet.wrpregistration.application.profile

import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.PendingEmailChange
import dev.grnet.wrpregistration.application.code.PendingValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationPage
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQuery
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.representative.OrganizationReadAccessDenied
import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RepresentativeProfileServiceTest {
    private val now = Instant.parse("2026-11-02T10:00:00Z")
    private val keycloakId = UUID.randomUUID()
    private val representativeId = UUID.randomUUID()
    private val organizationId = UUID.randomUUID()

    @Test
    fun `profile without organization has empty organization data`() {
        val representative = representative()
        val fixture =
            fixture(
                representative = representative,
                pendingEmail = "pending@example.com",
                organization = null,
            )

        val profile = fixture.service.getProfile(keycloakId)

        assertEquals(representative, profile.representative)
        assertEquals("pending@example.com", profile.pendingEmail)
        assertNull(profile.organization)
        assertEquals(emptyList(), profile.applications)
        assertEquals(emptyList(), profile.controlledRecords)
        assertEquals(0, fixture.applications.queries.size)
        assertEquals(0, fixture.records.queries.size)
    }

    @Test
    fun `profile loads every application and controlled record page`() {
        val representative = representative(organizationId)
        val organization = organization()
        val firstApplication = application("wrp-one")
        val secondApplication = application("wrp-two")
        val firstRecord = record("wrp-one")
        val secondRecord = record("wrp-two")
        val fixture =
            fixture(
                representative = representative,
                pendingEmail = null,
                organization = organization,
                applicationPages =
                    listOf(
                        RegistrationApplicationPage(
                            items = listOf(firstApplication),
                            total = 2,
                            limit = 200,
                            offset = 0,
                        ),
                        RegistrationApplicationPage(
                            items = listOf(secondApplication),
                            total = 2,
                            limit = 200,
                            offset = 1,
                        ),
                    ),
                recordPages =
                    listOf(
                        ControlledRegistrationRecordPage(
                            items = listOf(firstRecord),
                            total = 2,
                            limit = 200,
                            offset = 0,
                        ),
                        ControlledRegistrationRecordPage(
                            items = listOf(secondRecord),
                            total = 2,
                            limit = 200,
                            offset = 1,
                        ),
                    ),
            )

        val profile = fixture.service.getProfile(keycloakId)

        assertEquals(organization, profile.organization)
        assertEquals(listOf(firstApplication, secondApplication), profile.applications)
        assertEquals(listOf(firstRecord, secondRecord), profile.controlledRecords)
        assertEquals(
            listOf(ApplicationState.PENDING, ApplicationState.PENDING),
            profile.applications.map { it.state },
        )
        assertEquals(
            listOf(organizationId, organizationId),
            fixture.applications.queries.map { it.organizationInternalId },
        )
        assertEquals(
            listOf(null, null),
            fixture.applications.queries.map { it.state },
        )
        assertEquals(
            listOf(organizationId, organizationId),
            fixture.records.queries.map { it.organizationInternalId },
        )
        assertEquals(listOf(0, 1), fixture.applications.queries.map { it.offset })
        assertEquals(listOf(0, 1), fixture.records.queries.map { it.offset })
    }

    @Test
    fun `inactive and unverified organization members are denied before data queries`() {
        val member = representative(organizationId)
        for (denied in listOf(member.copy(active = false), member.copy(emailVerified = false))) {
            val fixture =
                fixture(
                    representative = denied,
                    pendingEmail = null,
                    organization = null,
                )
            assertFailsWith<OrganizationReadAccessDenied> {
                fixture.service.getProfile(keycloakId)
            }
            assertEquals(0, fixture.codes.requests)
            assertEquals(0, fixture.applications.queries.size)
            assertEquals(0, fixture.records.queries.size)
        }
    }

    @Test
    fun `unknown representative is rejected before profile queries`() {
        val fixture =
            fixture(
                representative = null,
                pendingEmail = null,
                organization = null,
            )

        assertFailsWith<RepresentativeNotFound> {
            fixture.service.getProfile(keycloakId)
        }

        assertEquals(0, fixture.codes.requests)
        assertEquals(0, fixture.applications.queries.size)
        assertEquals(0, fixture.records.queries.size)
    }

    private fun fixture(
        representative: Representative?,
        pendingEmail: String?,
        organization: Organization?,
        applicationPages: List<RegistrationApplicationPage> = emptyList(),
        recordPages: List<ControlledRegistrationRecordPage> = emptyList(),
    ): Fixture {
        val representatives = FakeRepresentativeRepository(representative)
        val codes = FakeValidationCodeRepository(pendingEmail)
        val applications = FakeRegistrationApplicationQueryRepository(applicationPages)
        val records = FakeControlledRecordQueryRepository(recordPages)

        return Fixture(
            service =
                RepresentativeProfileService(
                    representativeRepository = representatives,
                    validationCodeRepository = codes,
                    organizationRepository = FakeOrganizationRepository(organization),
                    applicationQueryRepository = applications,
                    controlledRecordQueryRepository = records,
                    clock = Clock.fixed(now, ZoneOffset.UTC),
                ),
            codes = codes,
            applications = applications,
            records = records,
        )
    }

    private fun representative(organizationInternalId: UUID? = null): Representative =
        Representative(
            internalID = representativeId,
            keycloakID = keycloakId,
            emailVerified = true,
            email = "maria@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = now,
            updatedAt = now,
            syncedAt = now,
            orgInternalId = organizationInternalId,
            joinedAt = organizationInternalId?.let { now },
        )

    private fun organization(): Organization =
        Organization(
            internalId = organizationId,
            organizationId = "org-acme",
            name = "ACME Greece",
            createdAt = now,
            updatedAt = now,
        )

    private fun application(wrpId: String): RegistrationApplication =
        RegistrationApplication(
            id = UUID.randomUUID(),
            organizationInternalId = organizationId,
            intent = ApplicationIntent.CREATE,
            state = ApplicationState.PENDING,
            wrpId = wrpId,
            submittedByInternalId = representativeId,
            submittedByName = "Maria Example",
            createdAt = now,
            updatedAt = now,
        )

    private fun record(wrpId: String): ControlledRegistrationRecord =
        ControlledRegistrationRecord(
            wrpId = wrpId,
            organizationId = "org-acme",
            dataJson = "{}",
            registrationCertificates = emptyList(),
            publishedAt = now,
            updatedAt = now,
        )

    private data class Fixture(
        val service: RepresentativeProfileService,
        val codes: FakeValidationCodeRepository,
        val applications: FakeRegistrationApplicationQueryRepository,
        val records: FakeControlledRecordQueryRepository,
    )
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {
    override fun existsByEmail(email: String): Boolean = error("Not used")

    override fun findByEmail(email: String): Representative? = error("Not used")

    override fun findByKeycloakId(keycloakId: UUID): Representative? = representative

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = error("Not used")

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? = error("Not used")

    override fun save(representative: Representative) = error("Not used")
}

private class FakeValidationCodeRepository(
    private val pendingEmail: String?,
) : ValidationCodeRepository {
    var requests = 0

    override fun createRegistration(code: NewRegistrationValidationCode) = error("Not used")

    override fun replaceEmailChange(code: NewEmailChangeValidationCode) = error("Not used")

    override fun createInvitation(code: dev.grnet.wrpregistration.application.code.NewInvitationValidationCode) = error("Not used")

    override fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: Instant,
    ): PendingEmailChange? {
        requests += 1
        return pendingEmail?.let(::PendingEmailChange)
    }

    override fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: Instant,
    ): PendingValidationCode? = error("Not used")

    override fun markUsed(
        codeId: UUID,
        usedAt: Instant,
    ): Boolean = error("Not used")
}

private class FakeOrganizationRepository(
    private val organization: Organization?,
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean = error("Not used")

    override fun findByInternalId(internalId: UUID): Organization? = organization

    override fun save(organization: Organization) = error("Not used")
}

private class FakeRegistrationApplicationQueryRepository(
    private val pages: List<RegistrationApplicationPage>,
) : RegistrationApplicationQueryRepository {
    val queries = mutableListOf<RegistrationApplicationQuery>()

    override fun findAll(query: RegistrationApplicationQuery): RegistrationApplicationPage {
        queries += query
        return pages.getOrElse(queries.lastIndex) {
            RegistrationApplicationPage(emptyList(), 0, query.limit, query.offset)
        }
    }

    override fun findApplicationHistory(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): List<ApplicationTransition> = error("Not used")

    override fun findApplicationDataJson(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): String? = error("Not used")
}

private class FakeControlledRecordQueryRepository(
    private val pages: List<ControlledRegistrationRecordPage>,
) : ControlledRegistrationRecordQueryRepository {
    val queries = mutableListOf<ControlledRegistrationRecordQuery>()

    override fun findAll(query: ControlledRegistrationRecordQuery): ControlledRegistrationRecordPage {
        queries += query
        return pages.getOrElse(queries.lastIndex) {
            ControlledRegistrationRecordPage(emptyList(), 0, query.limit, query.offset)
        }
    }
}
