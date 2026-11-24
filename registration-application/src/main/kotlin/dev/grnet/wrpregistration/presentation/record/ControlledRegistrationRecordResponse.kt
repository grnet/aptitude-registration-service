package dev.grnet.wrpregistration.presentation.record

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Instant

data class RegistrationCertificateResponse(
    val intendedUseIdentifier: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val certificateIdentifier: String?,
    val format: String,
    val value: String,
    val issuedAt: Instant,
    val status: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val revokedAt: Instant?,
) {
    companion object {
        fun from(certificate: RegistrationCertificate): RegistrationCertificateResponse =
            RegistrationCertificateResponse(
                intendedUseIdentifier =
                    certificate.intendedUseIdentifier,
                certificateIdentifier =
                    certificate.certificateIdentifier,
                format = certificate.format.name.lowercase(),
                value = certificate.value,
                issuedAt = certificate.issuedAt,
                status = certificate.status.name.lowercase(),
                revokedAt = certificate.revokedAt,
            )
    }
}

data class ControlledRegistrationRecordResponse(
    val wrpId: String,
    val organizationId: String,
    val data: JsonNode,
    val registrationCertificates: List<RegistrationCertificateResponse>,
    val publishedAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(
            record: ControlledRegistrationRecord,
            jsonMapper: JsonMapper,
        ): ControlledRegistrationRecordResponse =
            ControlledRegistrationRecordResponse(
                wrpId = record.wrpId,
                organizationId = record.organizationId,
                data = jsonMapper.readTree(record.dataJson),
                registrationCertificates =
                    record.registrationCertificates.map(
                        RegistrationCertificateResponse::from,
                    ),
                publishedAt = record.publishedAt,
                updatedAt = record.updatedAt,
            )
    }
}

data class ControlledRegistrationRecordPageResponse(
    val items: List<ControlledRegistrationRecordResponse>,
    val total: Long,
    val limit: Int,
    val offset: Int,
) {
    companion object {
        fun from(
            page: ControlledRegistrationRecordPage,
            jsonMapper: JsonMapper,
        ): ControlledRegistrationRecordPageResponse =
            ControlledRegistrationRecordPageResponse(
                items =
                    page.items.map { record ->
                        ControlledRegistrationRecordResponse.from(
                            record = record,
                            jsonMapper = jsonMapper,
                        )
                    },
                total = page.total,
                limit = page.limit,
                offset = page.offset,
            )
    }
}
