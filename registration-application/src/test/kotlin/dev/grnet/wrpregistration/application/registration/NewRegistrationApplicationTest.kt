package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NewRegistrationApplicationTest {
    private val targetRecordId =
        UUID.fromString(
            "37641dd0-83b0-4aa0-878f-9cafcb558791",
        )

    @Test
    fun `accepts valid create edit and revoke persistence data`() {
        val create =
            newApplication(
                intent = ApplicationIntent.CREATE,
                targetRecordId = null,
                data = "{}",
            )
        val edit =
            newApplication(
                intent = ApplicationIntent.EDIT,
                targetRecordId = targetRecordId,
                data = "{}",
            )
        val revoke =
            newApplication(
                intent = ApplicationIntent.REVOKE,
                targetRecordId = targetRecordId,
                data = null,
            )

        assertEquals(ApplicationIntent.CREATE, create.stateChange.application.intent)
        assertEquals(ApplicationIntent.EDIT, edit.stateChange.application.intent)
        assertEquals(ApplicationIntent.REVOKE, revoke.stateChange.application.intent)
    }

    @Test
    fun `create rejects target record and requires data`() {
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.CREATE,
                targetRecordId = targetRecordId,
                data = "{}",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.CREATE,
                targetRecordId = null,
                data = null,
            )
        }
    }

    @Test
    fun `edit requires target record and data`() {
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.EDIT,
                targetRecordId = null,
                data = "{}",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.EDIT,
                targetRecordId = targetRecordId,
                data = " ",
            )
        }
    }

    @Test
    fun `revoke requires target record and rejects data`() {
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.REVOKE,
                targetRecordId = null,
                data = null,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            newApplication(
                intent = ApplicationIntent.REVOKE,
                targetRecordId = targetRecordId,
                data = "{}",
            )
        }
    }

    private fun newApplication(
        intent: ApplicationIntent,
        targetRecordId: UUID?,
        data: String?,
    ): NewRegistrationApplication =
        NewRegistrationApplication(
            stateChange =
                RegistrationApplication.create(
                    id = UUID.randomUUID(),
                    organizationInternalId = UUID.randomUUID(),
                    intent = intent,
                    wrpId = "wrp-acme",
                    submittedByInternalId = UUID.randomUUID(),
                    submittedByName = "Maria Example",
                    createdAt = Instant.parse("2026-10-30T10:00:00Z"),
                ),
            targetRecordId = targetRecordId,
            canonicalDataJson = data,
        )
}
