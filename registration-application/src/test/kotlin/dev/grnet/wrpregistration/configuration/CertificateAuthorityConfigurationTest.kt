package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.certificates.CertificateAuthorityPort
import dev.grnet.wrpregistration.application.certificates.CertificateIssuanceRequest
import dev.grnet.wrpregistration.application.certificates.IntegrationUnavailable
import dev.grnet.wrpregistration.infrastructure.certificates.OpensslCertAuthority
import dev.grnet.wrpregistration.infrastructure.certificates.PartnerCertAuthority
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import java.time.Clock
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CertificateAuthorityConfigurationTest {
    private val runner =
        ApplicationContextRunner()
            .withUserConfiguration(
                CertAuthorityConfiguration::class.java,
                ClockFixture::class.java,
            )

    @Test
    fun defaultCaIsUnavailable() {
        runner.run { context ->
            val request = CertificateIssuanceRequest(UUID.randomUUID(), "wrp-1", "use-1")
            assertFailsWith<IntegrationUnavailable> {
                context.getBean(CertificateAuthorityPort::class.java).issue(request)
            }
        }
    }

    @Test
    fun invalidModesAndMissingPartnerFailStartup() {
        for (mode in listOf("invalid", "partner")) {
            runner
                .withPropertyValues("wrp.certificate-authority.mode=$mode")
                .run { context -> assertNotNull(context.startupFailure) }
        }
    }

    @Test
    fun partnerModeSelectsProvidedAdapter() {
        runner
            .withUserConfiguration(PartnerFixture::class.java)
            .withPropertyValues("wrp.certificate-authority.mode=partner")
            .run { context ->
                val request = CertificateIssuanceRequest(UUID.randomUUID(), "wrp-1", "use-1")
                val failure =
                    assertFailsWith<IllegalStateException> {
                        context.getBean(CertificateAuthorityPort::class.java).issue(request)
                    }
                assertEquals("Partner called for wrp-1", failure.message)
            }
    }

    @Test
    fun opensslModeSelectsOpenSslAdapter() {
        runner
            .withPropertyValues("wrp.certificate-authority.mode=openssl")
            .run { context ->
                assertTrue(
                    context.getBean(CertificateAuthorityPort::class.java)
                        is OpensslCertAuthority,
                )
            }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class ClockFixture {
        @Bean
        fun clock(): Clock = Clock.systemUTC()
    }

    @TestConfiguration(proxyBeanMethods = false)
    class PartnerFixture {
        @Bean
        fun partner(): PartnerCertAuthority = PartnerCertAuthority { error("Partner called for ${it.wrpId}") }
    }
}
