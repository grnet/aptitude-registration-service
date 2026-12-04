package dev.grnet.wrpregistration.domain.registration

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RegistrationApplicationTest {
    private val createdAt =
        Instant.parse("2026-10-30T08:00:00Z")

    private val updatedAt =
        Instant.parse("2026-10-30T09:00:00Z")

    private val representativeActor =
        ApplicationTransitionActor.Representative(
            internalId =
                UUID.fromString(
                    "461d58bc-830d-45ad-b81d-e060fb545135",
                ),
        )

    @Test
    fun `pending application can be withdrawn`() {
        val application = application()
        val withdrawnAt =
            Instant.parse("2026-10-30T10:00:00Z")

        val change =
            application.withdraw(
                withdrawnAt = withdrawnAt,
                actor = representativeActor,
            )
        val result = change.application

        assertEquals(
            ApplicationState.WITHDRAWN,
            result.state,
        )
        assertEquals(withdrawnAt, result.updatedAt)
        assertEquals(
            ApplicationState.PENDING,
            application.state,
        )
        assertEquals(updatedAt, application.updatedAt)
        assertEquals(
            ApplicationState.PENDING,
            change.transition.from,
        )
        assertEquals(
            ApplicationState.WITHDRAWN,
            change.transition.to,
        )
        assertEquals(withdrawnAt, change.transition.at)
        assertEquals(
            representativeActor,
            change.transition.actor,
        )
    }

    @Test
    fun `final application cannot be withdrawn`() {
        val application =
            application(
                state = ApplicationState.ACCEPTED,
            )

        assertFailsWith<InvalidApplicationStateTransition> {
            application.withdraw(
                withdrawnAt =
                    Instant.parse(
                        "2026-10-30T10:00:00Z",
                    ),
                actor = representativeActor,
            )
        }
    }

    @Test
    fun `pending application can be accepted by the registrar`() {
        val acceptedAt = Instant.parse("2026-10-30T10:00:00Z")
        val registrar = ApplicationTransitionActor.Registrar("automated")

        val change = application().accept(acceptedAt, registrar)

        assertEquals(ApplicationState.ACCEPTED, change.application.state)
        assertEquals(acceptedAt, change.application.updatedAt)
        assertEquals(ApplicationState.PENDING, change.transition.from)
        assertEquals(ApplicationState.ACCEPTED, change.transition.to)
        assertEquals(acceptedAt, change.transition.at)
        assertEquals(registrar, change.transition.actor)
    }

    @Test
    fun `final application cannot be accepted`() {
        assertFailsWith<InvalidApplicationStateTransition> {
            application(state = ApplicationState.WITHDRAWN).accept(
                Instant.parse("2026-10-30T10:00:00Z"),
                ApplicationTransitionActor.Registrar("automated"),
            )
        }
    }

    @Test
    fun `acceptance time cannot be before last update`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application().accept(
                    Instant.parse("2026-10-30T08:30:00Z"),
                    ApplicationTransitionActor.Registrar("automated"),
                )
            }

        assertEquals("Acceptance time cannot be before the last update", exception.message)
    }

    @Test
    fun `withdrawal time cannot be before last update`() {
        val application = application()

        val exception =
            assertFailsWith<IllegalArgumentException> {
                application.withdraw(
                    withdrawnAt =
                        Instant.parse(
                            "2026-10-30T08:30:00Z",
                        ),
                    actor = representativeActor,
                )
            }

        assertEquals(
            "Withdrawal time cannot be before the last update",
            exception.message,
        )
    }

    @Test
    fun `WRP ID cannot be empty`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application(wrpId = "")
            }

        assertEquals(
            "WRP ID must not be empty",
            exception.message,
        )
    }

    @Test
    fun `submitted-by name cannot be empty`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application(submittedByName = "")
            }

        assertEquals(
            "Submitted-by name must not be empty",
            exception.message,
        )
    }

    @Test
    fun `updated time cannot be before creation time`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application(
                    createdAt = updatedAt,
                    updatedAt = createdAt,
                )
            }

        assertEquals(
            "Updated time cannot be before creation time",
            exception.message,
        )
    }

    @Test
    fun `rejected application requires rejection reason`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application(
                    state = ApplicationState.REJECTED,
                    rejectionReason = null,
                )
            }

        assertEquals(
            "Rejection reason must exist only for rejected applications",
            exception.message,
        )
    }

    @Test
    fun `non-rejected application cannot have rejection reason`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                application(
                    state = ApplicationState.PENDING,
                    rejectionReason = "Not applicable",
                )
            }

        assertEquals(
            "Rejection reason must exist only for rejected applications",
            exception.message,
        )
    }

    @Test
    fun `create produces pending application and initial transition`() {
        val applicationId =
            UUID.fromString(
                "5f789f81-0066-43ef-b753-eb872a97f165",
            )
        val organizationInternalId =
            UUID.fromString(
                "13b573d1-8577-4c37-b3d3-c434bd40a28d",
            )
        val submittedByInternalId =
            UUID.fromString(
                "461d58bc-830d-45ad-b81d-e060fb545135",
            )

        val change =
            RegistrationApplication.create(
                id = applicationId,
                organizationInternalId = organizationInternalId,
                intent = ApplicationIntent.CREATE,
                wrpId = "wrp-acme",
                submittedByInternalId = submittedByInternalId,
                submittedByName = "Maria Example",
                createdAt = createdAt,
            )

        val application = change.application
        val transition = change.transition

        assertEquals(applicationId, application.id)
        assertEquals(
            organizationInternalId,
            application.organizationInternalId,
        )
        assertEquals(
            ApplicationIntent.CREATE,
            application.intent,
        )
        assertEquals(
            ApplicationState.PENDING,
            application.state,
        )
        assertEquals(createdAt, application.createdAt)
        assertEquals(createdAt, application.updatedAt)
        assertEquals(null, application.rejectionReason)
        assertEquals(null, transition.from)
        assertEquals(
            ApplicationState.PENDING,
            transition.to,
        )
        assertEquals(createdAt, transition.at)
        assertEquals(
            ApplicationTransitionActor.Representative(
                submittedByInternalId,
            ),
            transition.actor,
        )
    }

    @Test
    fun `initial transition must target pending state`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                ApplicationTransition(
                    from = null,
                    to = ApplicationState.ACCEPTED,
                    at = createdAt,
                    actor = representativeActor,
                )
            }

        assertEquals(
            "Initial transition must create a pending application",
            exception.message,
        )
    }

    @Test
    fun `registrar actor requires name`() {
        val exception =
            assertFailsWith<IllegalArgumentException> {
                ApplicationTransitionActor.Registrar(
                    name = "",
                )
            }

        assertEquals(
            "Registrar name must not be empty",
            exception.message,
        )
    }

    private fun application(
        state: ApplicationState = ApplicationState.PENDING,
        rejectionReason: String? = null,
        wrpId: String = "wrp-acme",
        submittedByName: String = "Maria Example",
        createdAt: Instant = this.createdAt,
        updatedAt: Instant = this.updatedAt,
    ): RegistrationApplication =
        RegistrationApplication(
            id =
                UUID.fromString(
                    "5f789f81-0066-43ef-b753-eb872a97f165",
                ),
            organizationInternalId =
                UUID.fromString(
                    "13b573d1-8577-4c37-b3d3-c434bd40a28d",
                ),
            intent = ApplicationIntent.CREATE,
            state = state,
            wrpId = wrpId,
            submittedByInternalId =
                UUID.fromString(
                    "461d58bc-830d-45ad-b81d-e060fb545135",
                ),
            submittedByName = submittedByName,
            rejectionReason = rejectionReason,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
}
