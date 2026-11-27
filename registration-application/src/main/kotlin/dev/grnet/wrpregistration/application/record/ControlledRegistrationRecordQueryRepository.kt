package dev.grnet.wrpregistration.application.record

import java.time.Instant
import java.util.UUID

enum class RegistrationCertificateFormat {
    JWT,
    CWT,
    X509,
}

enum class RegistrationCertificateStatus {
    VALID,
    REVOKED,
}

data class RegistrationCertificate(
    val intendedUseIdentifier: String,
    val certificateIdentifier: String?,
    val format: RegistrationCertificateFormat,
    val value: String,
    val issuedAt: Instant,
    val status: RegistrationCertificateStatus,
    val revokedAt: Instant?,
) {
    init {
        require(intendedUseIdentifier.isNotBlank()) {
            "Intended use identifier must not be blank"
        }
        require(certificateIdentifier == null || certificateIdentifier.isNotBlank()) {
            "Certificate identifier must not be blank"
        }

        require(value.isNotBlank()) {
            "Certificate value must not be blank"
        }

        require((status == RegistrationCertificateStatus.REVOKED) == (revokedAt != null)) {
            "Only revoked certs must have a revoked timestamp"
        }
    }
}

data class ControlledRegistrationRecord(
    val wrpId: String,
    val organizationId: String,
    val dataJson: String,
    val registrationCertificates: List<RegistrationCertificate>,
    val publishedAt: Instant,
    val updatedAt: Instant,
) {
    init {
        require(wrpId.isNotBlank()) {
            "Controlled Registration record WRP ID must not be blank"
        }
        require(organizationId.isNotBlank()) {
            "Controlled Registration record Organization ID must not be blank"
        }
        require(dataJson.isNotBlank()) {
            "Controlled Registration record data must not be blank"
        }
    }
}

data class ControlledRegistrationRecordQuery(
    val organizationInternalId: UUID,
    val limit: Int = 50,
    val offset: Int = 0,
) {
    init {
        require(limit in 1..200) {
            "Limit to be between 1 and 200"
        }
        require(offset >= 0) {
            "offset must not be negative"
        }
    }
}

data class ControlledRegistrationRecordPage(
    val items: List<ControlledRegistrationRecord>,
    val total: Long,
    val limit: Int,
    val offset: Int,
) {
    init {
        require(total >= 0) {
            "total must not be negative"
        }
    }
}

interface ControlledRegistrationRecordQueryRepository {
    /** Returns the published records visible to one Organization. */
    fun findAll(query: ControlledRegistrationRecordQuery): ControlledRegistrationRecordPage
}
