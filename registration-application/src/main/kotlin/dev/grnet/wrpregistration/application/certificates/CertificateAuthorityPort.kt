package dev.grnet.wrpregistration.application.certificates

import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import java.util.UUID

data class CertificateIssuanceRequest(
    val operationId: UUID,
    val wrpId: String,
    val intendedUseIdentifier: String,
)

fun interface CertificateAuthorityPort {
    fun issue(request: CertificateIssuanceRequest): RegistrationCertificate
}
