package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepresentativeIdentitySynchronizerTest {
    private val now = Instant.parse("2026-12-01T12:00:00Z")
    private val keycloakId = UUID.randomUUID()
    private val organizationId = UUID.randomUUID()

    @Test
    fun `changed name and email from the token are stored and the Organization is kept`() {
        val repository = SyncRepresentativeRepository(stored())

        val updated =
            synchronizer(repository).synchronize(
                RepresentativeIdentityClaims(keycloakId, "eleni@other.example", "Eleni", "Papadopoulou"),
            )

        assertTrue(updated)
        val saved = checkNotNull(repository.saved)
        assertEquals("eleni@other.example", saved.email)
        assertEquals("Eleni", saved.firstName)
        assertEquals("Papadopoulou", saved.lastName)
        assertEquals(organizationId, saved.orgInternalId)
        assertEquals(now, saved.syncedAt)
        assertEquals(now, saved.updatedAt)
    }

    @Test
    fun `unchanged identity writes nothing`() {
        val repository = SyncRepresentativeRepository(stored())

        val updated =
            synchronizer(repository).synchronize(
                RepresentativeIdentityClaims(keycloakId, "maria@grnet.gr", "Maria", "Example"),
            )

        assertFalse(updated)
        assertNull(repository.saved)
        assertEquals(0, repository.lockedReads)
    }

    @Test
    fun `claims missing from the token keep the stored values`() {
        val repository = SyncRepresentativeRepository(stored())

        synchronizer(repository).synchronize(
            RepresentativeIdentityClaims(keycloakId, email = null, firstName = "Eleni", lastName = " "),
        )

        val saved = checkNotNull(repository.saved)
        assertEquals("maria@grnet.gr", saved.email)
        assertEquals("Eleni", saved.firstName)
        assertEquals("Example", saved.lastName)
    }

    @Test
    fun `tokens of unknown Users are ignored`() {
        val repository = SyncRepresentativeRepository(null)

        val updated =
            synchronizer(repository).synchronize(
                RepresentativeIdentityClaims(keycloakId, "maria@grnet.gr", "Maria", "Example"),
            )

        assertFalse(updated)
        assertNull(repository.saved)
    }

    private fun synchronizer(repository: RepresentativeRepository) =
        RepresentativeIdentitySynchronizer(
            representativeRepository = repository,
            clock = Clock.fixed(now, ZoneOffset.UTC),
        )

    private fun stored(): Representative {
        val registeredAt = Instant.parse("2026-11-01T10:00:00Z")
        return Representative(
            internalID = UUID.randomUUID(),
            keycloakID = keycloakId,
            email = "maria@grnet.gr",
            firstName = "Maria",
            lastName = "Example",
            createdAt = registeredAt,
            updatedAt = registeredAt,
            syncedAt = registeredAt,
            emailVerified = true,
            orgInternalId = organizationId,
            joinedAt = registeredAt,
        )
    }
}

private class SyncRepresentativeRepository(
    private val stored: Representative?,
) : RepresentativeRepository {
    var saved: Representative? = null
        private set
    var lockedReads = 0
        private set

    override fun existsByEmail(email: String): Boolean = error("Not used")

    override fun findByEmail(email: String): Representative? = error("Not used")

    override fun findByKeycloakId(keycloakId: UUID): Representative? = stored?.takeIf { it.keycloakID == keycloakId }

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> = error("Not used")

    override fun findByInternalIdForUpdate(internalId: UUID): Representative? {
        lockedReads += 1
        return stored?.takeIf { it.internalID == internalId }
    }

    override fun save(representative: Representative) {
        saved = representative
    }
}
