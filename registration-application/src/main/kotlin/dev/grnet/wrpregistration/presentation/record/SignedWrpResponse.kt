package dev.grnet.wrpregistration.presentation.record

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.time.Instant

/**
 * The payload of the APTITUDE `SignedWRP` statement: the issuer, the time
 * it was issued, and the published record (`PublishedWalletRelyingParty`).
 */
data class SignedWrpResponse(
    val iss: String,
    val iat: Long,
    val data: ObjectNode,
) {
    companion object {
        fun from(
            record: ControlledRegistrationRecord,
            issuer: String,
            issuedAt: Instant,
            jsonMapper: JsonMapper,
        ): SignedWrpResponse =
            SignedWrpResponse(
                iss = issuer,
                iat = issuedAt.epochSecond,
                data = publishedData(record, jsonMapper),
            )

        /**
         * The data snapshot of the record without `postalAddress`, which is
         * not published, plus the extension properties `oeId`,
         * `organizationId` and `registrationCertificates`.
         */
        internal fun publishedData(
            record: ControlledRegistrationRecord,
            jsonMapper: JsonMapper,
        ): ObjectNode {
            val data = jsonMapper.readTree(record.dataJson) as ObjectNode
            data.remove(POSTAL_ADDRESS)
            data.put("oeId", record.wrpId)
            data.put("organizationId", record.organizationId)
            data.set(
                "registrationCertificates",
                jsonMapper.valueToTree(
                    record.registrationCertificates.map(PublishedCertificateResponse::from),
                ),
            )
            return data
        }

        private const val POSTAL_ADDRESS = "postalAddress"
    }
}

/** The payload of the APTITUDE `SignedWRPArray` statement: one page of published records. */
data class SignedWrpArrayResponse(
    val iss: String,
    val iat: Long,
    val data: List<ObjectNode>,
    val pagination: PaginationResponse,
)

data class PaginationResponse(
    @get:JsonProperty("next_cursor")
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    val nextCursor: String?,
    @get:JsonProperty("has_next_page")
    val hasNextPage: Boolean,
)

/** A recorded certificate, as the APTITUDE `RegistrationCertificate` extension. */
data class PublishedCertificateResponse(
    val certificateType: String,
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
        /**
         * Every recorded certificate belongs to an intended use, so it is a
         * WRPRC. TODO: take the type from the certificate once WRPACs and
         * sign/seal certificates are recorded too.
         */
        private const val WRPRC = "WRPRC"

        fun from(certificate: RegistrationCertificate): PublishedCertificateResponse =
            PublishedCertificateResponse(
                certificateType = WRPRC,
                intendedUseIdentifier = certificate.intendedUseIdentifier,
                certificateIdentifier = certificate.certificateIdentifier,
                format = certificate.format.name.lowercase(),
                value = certificate.value,
                issuedAt = certificate.issuedAt,
                status = certificate.status.name.lowercase(),
                revokedAt = certificate.revokedAt,
            )
    }
}
