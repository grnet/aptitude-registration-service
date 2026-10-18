package com.example.wrpregistration.domain.representatives

import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class RepresentativeTest {

    @Test
    fun `representative without organization can join one`() {
        val representative = createRepresentative()
        val organizationId = UUID.randomUUID()
        val joinedAt = Instant.parse("2026-10-18T12:00:00Z")

        val joinedRepresentative =
            representative.joinOrganization(
                orgInternalId = organizationId,
                joinedAt = joinedAt,
            )

        assertNull(representative.orgInternalId)
        assertNull(representative.joinedAt)

        assertEquals(
            organizationId,
            joinedRepresentative.orgInternalId,
        )
        assertEquals(joinedAt, joinedRepresentative.joinedAt)
        assertEquals(joinedAt, joinedRepresentative.updatedAt)
    }

    @Test
    fun `representative cannot join a second organization`() {
        val firstOrganizationId = UUID.randomUUID()
        val secondOrganizationId = UUID.randomUUID()
        val firstJoinTime =
            Instant.parse("2026-10-18T12:00:00Z")

        val representative =
            createRepresentative().joinOrganization(
                orgInternalId = firstOrganizationId,
                joinedAt = firstJoinTime,
            )

        val exception =
            assertFailsWith<
                    RepresentativeAlreadyToOrganization
                    > {
                representative.joinOrganization(
                    orgInternalId = secondOrganizationId,
                    joinedAt = Instant.parse(
                        "2026-10-18T13:00:00Z",
                    ),
                )
            }

        assertEquals(
            representative.internalID,
            exception.representativeId,
        )
    }

    @Test
    fun `organization and joined time must appear together`() {
        assertFailsWith<IllegalArgumentException> {
            createRepresentative(
                orgInternalId = UUID.randomUUID(),
                joinedAt = null,
            )
        }

        assertFailsWith<IllegalArgumentException> {
            createRepresentative(
                orgInternalId = null,
                joinedAt = Instant.parse(
                    "2026-10-18T12:00:00Z",
                ),
            )
        }
    }

    private fun createRepresentative(
        orgInternalId: UUID? = null,
        joinedAt: Instant? = null,
    ): Representative {
        val timestamp =
            Instant.parse("2026-10-18T10:00:00Z")

        return Representative(
            internalID =
                UUID.fromString(
                    "461d58bc-830d-45ad-b81d-e060fb545135",
                ),
            keycloakID =
                UUID.fromString(
                    "08d7e1a3-cfc7-4828-a5f0-1a55a9f3ac52",
                ),
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            createdAt = timestamp,
            updatedAt = timestamp,
            syncedAt = timestamp,
            orgInternalId = orgInternalId,
            joinedAt = joinedAt,
        )
    }
}