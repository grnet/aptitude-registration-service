package dev.grnet.wrpregistration.configuration

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("wrp.certificate-authority")
data class CertificateAuthorityProperties(
    val mode: Mode = Mode.UNAVAILABLE,
    val executable: String = "openssl",
    val timeout: Duration = Duration.ofSeconds(10),
) {
    enum class Mode {
        UNAVAILABLE,
        OPENSSL,
        PARTNER,
    }
}
