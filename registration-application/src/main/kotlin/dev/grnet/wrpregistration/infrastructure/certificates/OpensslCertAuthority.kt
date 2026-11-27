package dev.grnet.wrpregistration.infrastructure.certificates

import dev.grnet.wrpregistration.application.certificates.CertificateAuthorityPort
import dev.grnet.wrpregistration.application.certificates.CertificateIssuanceRequest
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.util.Base64

class OpensslCertAuthority(
    private val executable: String,
    private val timeout: Duration,
    private val clock: Clock,
    private val processRunner: ProcessRunner,
) : CertificateAuthorityPort {
    /** Generates a short-lived DER X.509 certificate and returns it as Base64. */
    override fun issue(request: CertificateIssuanceRequest): RegistrationCertificate {
        require(request.wrpId.matches(Regex("[A-Za-z0-9._-]+"))) {
            "WRP ID contains unsupported certificate subject characters"
        }
        val directory = Files.createTempDirectory("wrp-openssl-${request.operationId}-")
        try {
            val key = directory.resolve("private-key.pem")
            val der = directory.resolve("cert.der")
            val result =
                processRunner.run(
                    command =
                        listOf(
                            executable,
                            "req",
                            "-x509",
                            "-newkey",
                            "rsa:2048",
                            "-nodes",
                            "-keyout",
                            key.toString(),
                            "-out",
                            der.toString(),
                            "-outform",
                            "DER",
                            "-days",
                            "1",
                            "-subj",
                            "/CN=${request.wrpId}",
                        ),
                    workingDirectory = directory,
                    timeout = timeout,
                )
            check(result.exitCode == 0) { "OpenSSL certificate issuance failed" }
            val bytes = Files.readAllBytes(der)
            require(bytes.isNotEmpty()) { "OpenSSL returned an empty certificate" }
            return RegistrationCertificate(
                intendedUseIdentifier = request.intendedUseIdentifier,
                certificateIdentifier = sha256(bytes),
                format = RegistrationCertificateFormat.X509,
                value = Base64.getEncoder().encodeToString(bytes),
                issuedAt = clock.instant(),
                status = RegistrationCertificateStatus.VALID,
                revokedAt = null,
            )
        } finally {
            Files.walk(directory).use { files ->
                files
                    .sorted(Comparator.reverseOrder())
                    .forEach(Files::deleteIfExists)
            }
        }
    }

    private fun sha256(value: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(value)
            .joinToString("") { "%02x".format(it) }
}
