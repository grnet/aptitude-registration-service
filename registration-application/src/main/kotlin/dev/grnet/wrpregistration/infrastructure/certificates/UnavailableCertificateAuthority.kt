package dev.grnet.wrpregistration.infrastructure.certificates

import dev.grnet.wrpregistration.application.certificates.CertificateAuthorityPort
import dev.grnet.wrpregistration.application.certificates.CertificateIssuanceRequest
import dev.grnet.wrpregistration.application.certificates.IntegrationUnavailable
import dev.grnet.wrpregistration.application.record.RegistrationCertificate

class UnavailableCertificateAuthority: CertificateAuthorityPort{
    override fun issue(request: CertificateIssuanceRequest): RegistrationCertificate =
        throw IntegrationUnavailable()
}