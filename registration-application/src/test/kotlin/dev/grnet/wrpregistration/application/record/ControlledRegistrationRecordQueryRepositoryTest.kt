package dev.grnet.wrpregistration.application.record

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ControlledRegistrationRecordQueryRepositoryTest {
    private val issuedAt =
        Instant.parse("2026-10-30T10:00:00Z")

    @Test
    fun `valid certificate does not have revoked timestamp`() {
        val certificate =
            certificate(
                status = RegistrationCertificateStatus.VALID,
                revokedAt = null,
            )

        assertEquals(
            RegistrationCertificateStatus.VALID,
            certificate.status,
        )
        assertNull(certificate.revokedAt)
    }

    @Test
    fun `revoked certificate requires revoked timestamp`() {
        val revokedAt = Instant.parse("2026-10-31T10:00:00Z")
        val certificate =
            certificate(
                status = RegistrationCertificateStatus.REVOKED,
                revokedAt = revokedAt,
            )

        assertEquals(revokedAt, certificate.revokedAt)
    }

    @Test
    fun `certificate rejects inconsistent status and timestamp`() {
        assertFailsWith<IllegalArgumentException> {
            certificate(
                status = RegistrationCertificateStatus.VALID,
                revokedAt =
                    Instant.parse("2026-10-31T10:00:00Z"),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            certificate(
                status = RegistrationCertificateStatus.REVOKED,
                revokedAt = null,
            )
        }
    }

    @Test
    fun `certificate rejects blank required values`() {
        assertFailsWith<IllegalArgumentException> {
            certificate(intendedUseIdentifier = " ")
        }
        assertFailsWith<IllegalArgumentException> {
            certificate(certificateIdentifier = "")
        }
        assertFailsWith<IllegalArgumentException> {
            certificate(value = "")
        }
    }

    @Test
    fun `controlled record rejects blank required values`() {
        assertFailsWith<IllegalArgumentException> {
            record(wrpId = "")
        }
        assertFailsWith<IllegalArgumentException> {
            record(organizationId = " ")
        }
        assertFailsWith<IllegalArgumentException> {
            record(dataJson = "")
        }
    }

    @Test
    fun `query accepts pagination boundaries`() {
        val minimum =
            ControlledRegistrationRecordQuery(
                organizationInternalId = UUID.randomUUID(),
                limit = 1,
                offset = 0,
            )
        val maximum =
            ControlledRegistrationRecordQuery(
                organizationInternalId = UUID.randomUUID(),
                limit = 200,
                offset = 10,
            )

        assertEquals(1, minimum.limit)
        assertEquals(200, maximum.limit)
    }

    @Test
    fun `query rejects invalid pagination`() {
        assertFailsWith<IllegalArgumentException> {
            ControlledRegistrationRecordQuery(
                organizationInternalId = UUID.randomUUID(),
                limit = 0,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            ControlledRegistrationRecordQuery(
                organizationInternalId = UUID.randomUUID(),
                limit = 201,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            ControlledRegistrationRecordQuery(
                organizationInternalId = UUID.randomUUID(),
                offset = -1,
            )
        }
    }

    @Test
    fun `page rejects negative total`() {
        assertFailsWith<IllegalArgumentException> {
            ControlledRegistrationRecordPage(
                items = emptyList(),
                total = -1,
                limit = 50,
                offset = 0,
            )
        }
    }

    private fun certificate(
        intendedUseIdentifier: String = "use-payment",
        certificateIdentifier: String? = "certificate-1",
        value: String = "header.payload.signature",
        status: RegistrationCertificateStatus =
            RegistrationCertificateStatus.VALID,
        revokedAt: Instant? = null,
    ): RegistrationCertificate =
        RegistrationCertificate(
            intendedUseIdentifier = intendedUseIdentifier,
            certificateIdentifier = certificateIdentifier,
            format = RegistrationCertificateFormat.JWT,
            value = value,
            issuedAt = issuedAt,
            status = status,
            revokedAt = revokedAt,
        )

    private fun record(
        wrpId: String = "wrp-acme",
        organizationId: String = "org-acme",
        dataJson: String = "{\"identifier\":[]}",
    ): ControlledRegistrationRecord =
        ControlledRegistrationRecord(
            wrpId = wrpId,
            organizationId = organizationId,
            dataJson = dataJson,
            registrationCertificates = emptyList(),
            publishedAt = issuedAt,
            updatedAt = issuedAt,
        )
}
