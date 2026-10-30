package com.example.wrpregistration.application.registration

import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
import com.example.wrpregistration.domain.registration.ApplicationStateChange
import com.example.wrpregistration.domain.registration.ApplicationTransition
import com.example.wrpregistration.domain.registration.ApplicationTransitionActor
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class RegistrationApplicationServiceTest {

    private val now =
        Instant.parse("2026-10-30T12:00:00Z")

    private val clock =
        Clock.fixed(now, ZoneOffset.UTC)

    private val applicationId = UUID.fromString(
        "5f789f81-0066-43ef-b753-eb872a97f165",
    )

    private val organizationInternalId = UUID.fromString(
        "13b573d1-8577-4c37-b3d3-c434bd40a28d",
    )

    private val representativeInternalId = UUID.fromString(
        "461d58bc-830d-45ad-b81d-e060fb545135",
    )

    private val representativeKeycloakId = UUID.fromString(
        "b86f2680-6b7c-4830-9025-0358724ab12f",
    )

    @Test
    fun `withdraws pending application`() {
        val representative = representative(
            organizationInternalId,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service = service(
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

        val appliedChange = assertNotNull(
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
    fun `denies representative without organization`() {
        val representative = representative(
            organizationInternalId = null,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service = service(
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
        val service = service(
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
        val representative = representative(
            organizationInternalId,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = null,
            )
        val service = service(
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
        val representative = representative(
            organizationInternalId,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(
                    state = ApplicationState.ACCEPTED,
                ),
            )
        val service = service(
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
        val representative = representative(
            organizationInternalId,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
                applyResult = false,
            )
        val service = service(
            applicationRepository,
            FakeRepresentativeRepository(representative),
        )

        assertFailsWith<RegistrationApplicationNotPending> {
            service.withdraw(command())
        }

        assertNotNull(applicationRepository.appliedChange)
    }

    @Test
    fun `lists applications of representative organization`() {
        val representative = representative(
            organizationInternalId,
        )
        val expectedPage = RegistrationApplicationPage(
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
        val service = service(
            applicationRepository,
            FakeRepresentativeRepository(representative),
        )

        val result = service.list(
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
        val representative = representative(
            organizationInternalId = null,
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = application(),
            )
        val service = service(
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
        val expectedHistory = listOf(
            ApplicationTransition(
                from = null,
                to = ApplicationState.PENDING,
                at = expectedApplication.createdAt,
                actor = ApplicationTransitionActor.Representative(
                    representativeInternalId,
                ),
            ),
        )
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = expectedApplication,
                history = expectedHistory,
            )
        val service = service(
            applicationRepository,
            FakeRepresentativeRepository(
                representative(organizationInternalId),
            ),
        )

        val result = service.get(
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
    }

    @Test
    fun `does not get application outside representative organization`() {
        val applicationRepository =
            FakeRegistrationApplicationRepository(
                application = null,
            )
        val service = service(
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
        val service = service(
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

    private fun command() =
        WithdrawRegistrationApplicationCommand(
            representativeKeycloakId =
                representativeKeycloakId,
            applicationId = applicationId,
        )

    private fun service(
        applicationRepository:
            FakeRegistrationApplicationRepository,
        representativeRepository: RepresentativeRepository,
    ) =
        RegistrationApplicationService(
            applicationRepository = applicationRepository,
            applicationQueryRepository = applicationRepository,
            representativeRepository = representativeRepository,
            clock = clock,
        )

    private fun application(
        state: ApplicationState =
            ApplicationState.PENDING,
    ) =
        RegistrationApplication(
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

    private fun representative(
        organizationInternalId: UUID?,
    ) =
        Representative(
            internalID = representativeInternalId,
            keycloakID = representativeKeycloakId,
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            active = true,
            orgInternalId = organizationInternalId,
            joinedAt = organizationInternalId?.let {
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
) : RegistrationApplicationRepository,
    RegistrationApplicationQueryRepository {

    var requestedApplicationId: UUID? = null
        private set

    var requestedOrganizationId: UUID? = null
        private set

    var appliedChange: ApplicationStateChange? = null
        private set

    var requestedQuery: RegistrationApplicationQuery? = null
        private set

    var requestedHistoryApplicationId: UUID? = null
        private set

    var requestedHistoryOrganizationId: UUID? = null
        private set

    override fun create(
        newApplication: NewRegistrationApplication,
    ) = Unit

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

    override fun applyStateChange(
        change: ApplicationStateChange,
    ): Boolean {
        appliedChange = change
        return applyResult
    }

    override fun findAll(
        query: RegistrationApplicationQuery,
    ): RegistrationApplicationPage {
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
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {

    override fun findByKeycloakId(
        keycloakId: UUID,
    ): Representative? =
        representative?.takeIf {
            it.keycloakID == keycloakId
        }

    override fun findRepresentativesByOrganizationId(
        orgInternalId: UUID,
    ): List<Representative> = emptyList()

    override fun save(
        representative: Representative,
    ) = Unit
}
