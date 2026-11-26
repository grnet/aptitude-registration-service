package dev.grnet.wrpregistration.infrastructure.certificates

import dev.grnet.wrpregistration.application.certificates.CertificateIssuanceRequest
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenSslCertificateAuthorityTest {
    @Test
    fun `maps DER output to base64 X509 certificate`() {
        val authority =
            OpensslCertAuthority(
                executable = "openssl",
                timeout = Duration.ofSeconds(1),
                clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                processRunner = FakeProcessRunner(byteArrayOf(1, 2, 3)),
            )
        val certificate =
            authority.issue(
                CertificateIssuanceRequest(UUID.randomUUID(), "wrp-1", "use-1"),
            )
        assertEquals(RegistrationCertificateFormat.X509, certificate.format)
        assertEquals("AQID", certificate.value)
        assertTrue(certificate.certificateIdentifier!!.isNotBlank())
    }

    private class FakeProcessRunner(
        private val der: ByteArray,
    ) : ProcessRunner {
        override fun run(
            command: List<String>,
            workingDirectory: java.nio.file.Path,
            timeout: Duration,
        ): ProcessResult {
            java.nio.file.Files
                .write(workingDirectory.resolve("cert.der"), der)
            return ProcessResult(0, ByteArray(0), ByteArray(0))
        }
    }
}
