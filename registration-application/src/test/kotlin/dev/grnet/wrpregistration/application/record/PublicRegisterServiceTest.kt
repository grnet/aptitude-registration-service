package dev.grnet.wrpregistration.application.record

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PublicRegisterServiceTest {
    private val published =
        ControlledRegistrationRecord(
            wrpId = "VATEL-123",
            organizationId = "org-example",
            dataJson = "{\"identifier\":[]}",
            registrationCertificates = emptyList(),
            publishedAt = Instant.parse("2026-12-01T10:00:00Z"),
            updatedAt = Instant.parse("2026-12-01T10:00:00Z"),
        )

    private val service =
        PublicRegisterService(
            recordQueryRepository =
                object : PublishedRegistrationRecordQueryRepository {
                    override fun findPublished(wrpId: String) = published.takeIf { it.wrpId == wrpId }

                    override fun search(search: PublicRegisterSearch) = PublishedRecordPage(listOf(published), null)
                },
        )

    @Test
    fun `returns the published record with the OE ID`() {
        assertEquals(published, service.get("VATEL-123"))
    }

    @Test
    fun `a WRP that is not published is not found`() {
        val exception =
            assertFailsWith<PublicRecordNotFound> {
                service.get("VATEL-404")
            }

        assertEquals("VATEL-404", exception.oeId)
    }

    @Test
    fun `a search limit must be between 1 and 200`() {
        assertFailsWith<IllegalArgumentException> { PublicRegisterSearch(limit = 0) }
        assertFailsWith<IllegalArgumentException> { PublicRegisterSearch(limit = 201) }
    }
}
