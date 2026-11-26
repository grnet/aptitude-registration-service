package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.certificates.CertificateAuthorityPort
import dev.grnet.wrpregistration.infrastructure.certificates.PartnerCertAuthority
import dev.grnet.wrpregistration.infrastructure.certificates.UnavailableCertificateAuthority
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.core.env.Environment

@Configuration(proxyBeanMethods = false)
class CertAuthorityConfiguration {

    @Bean
    @Primary
    fun certificateAuthority(
        environment: Environment,
        partner: ObjectProvider<PartnerCertAuthority>
    ): CertificateAuthorityPort =
        when (environment.getProperty("wrp.certificate-authority.mode", "unavailable")) {
            "unavailable" -> UnavailableCertificateAuthority()
            "partner" -> {
                val adapter = checkNotNull(partner.stream().toList().singleOrNull()) {
                    "CA mode 'partner' requires exactly one PCA bean"
                }
                CertificateAuthorityPort(adapter::issue)
            }
            else -> error("wrp.certificate-authority.mode must be 'unavailable' or 'partner'")
        }
}