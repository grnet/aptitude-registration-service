package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.certificates.CertificateAuthorityPort
import dev.grnet.wrpregistration.infrastructure.certificates.DefaultProcessRunner
import dev.grnet.wrpregistration.infrastructure.certificates.OpensslCertAuthority
import dev.grnet.wrpregistration.infrastructure.certificates.PartnerCertAuthority
import dev.grnet.wrpregistration.infrastructure.certificates.ProcessRunner
import dev.grnet.wrpregistration.infrastructure.certificates.UnavailableCertificateAuthority
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import java.time.Clock

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CertificateAuthorityProperties::class)
class CertAuthorityConfiguration {
    @Bean
    fun processRunner(): ProcessRunner = DefaultProcessRunner()

    @Bean
    @Primary
    fun certificateAuthority(
        properties: CertificateAuthorityProperties,
        partner: ObjectProvider<PartnerCertAuthority>,
        processRunner: ProcessRunner,
        clock: Clock,
    ): CertificateAuthorityPort =
        when (properties.mode) {
            CertificateAuthorityProperties.Mode.UNAVAILABLE -> UnavailableCertificateAuthority()
            CertificateAuthorityProperties.Mode.PARTNER -> {
                val adapter =
                    checkNotNull(partner.stream().toList().singleOrNull()) {
                        "CA mode 'partner' requires exactly one PCA bean"
                    }
                CertificateAuthorityPort(adapter::issue)
            }
            CertificateAuthorityProperties.Mode.OPENSSL ->
                OpensslCertAuthority(
                    executable = properties.executable,
                    timeout = properties.timeout,
                    clock = clock,
                    processRunner = processRunner,
                )
        }
}
