package dev.grnet.wrpregistration.presentation.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ControlledRegistrationRecordResponseTest {
    private val jsonMapper =
        JsonMapper
            .builder()
            .addModule(KotlinModule.Builder().build())
            .build()

    @Test
    fun `maps page with nested data and certificate history`() {
        val publishedAt = Instant.parse("2026-10-30T10:00:00Z")
        val revokedAt = Instant.parse("2026-10-31T10:00:00Z")
        val page =
            ControlledRegistrationRecordPage(
                items =
                    listOf(
                        ControlledRegistrationRecord(
                            wrpId = "wrp-acme",
                            organizationId = "org-acme",
                            dataJson =
                                """
                                {
                                  "identifier": [
                                    {"identifier": "wrp-acme"}
                                  ],
                                  "legalName": "ACME WRP"
                                }
                                """.trimIndent(),
                            registrationCertificates =
                                listOf(
                                    certificate(
                                        identifier = "certificate-valid",
                                        status = RegistrationCertificateStatus.VALID,
                                        revokedAt = null,
                                    ),
                                    certificate(
                                        identifier = "certificate-revoked",
                                        status = RegistrationCertificateStatus.REVOKED,
                                        revokedAt = revokedAt,
                                    ),
                                ),
                            publishedAt = publishedAt,
                            updatedAt = revokedAt,
                        ),
                    ),
                total = 1,
                limit = 20,
                offset = 5,
            )

        val response =
            ControlledRegistrationRecordPageResponse.from(
                page = page,
                jsonMapper = jsonMapper,
            )

        assertEquals(1L, response.total)
        assertEquals(20, response.limit)
        assertEquals(5, response.offset)

        val item = response.items.single()
        assertEquals("wrp-acme", item.wrpId)
        assertEquals("org-acme", item.organizationId)
        assertEquals(
            "wrp-acme",
            item.data["identifier"][0]["identifier"].asString(),
        )
        assertEquals("ACME WRP", item.data["legalName"].asString())
        assertEquals(
            listOf("valid", "revoked"),
            item.registrationCertificates.map { it.status },
        )
        assertTrue(
            item.registrationCertificates.all { it.format == "jwt" },
        )
        assertNull(item.registrationCertificates.first().revokedAt)
        assertEquals(
            revokedAt,
            item.registrationCertificates.last().revokedAt,
        )
    }

    @Test
    fun `serialization omits absent certificate fields`() {
        val response =
            RegistrationCertificateResponse.from(
                certificate(
                    identifier = null,
                    status = RegistrationCertificateStatus.VALID,
                    revokedAt = null,
                ),
            )

        val json = jsonMapper.writeValueAsString(response)

        assertFalse(json.contains("certificateIdentifier"))
        assertFalse(json.contains("revokedAt"))
        assertTrue(json.contains("\"format\":\"jwt\""))
        assertTrue(json.contains("\"status\":\"valid\""))
    }

    private fun certificate(
        identifier: String?,
        status: RegistrationCertificateStatus,
        revokedAt: Instant?,
    ): RegistrationCertificate =
        RegistrationCertificate(
            intendedUseIdentifier = "use-payment",
            certificateIdentifier = identifier,
            format = RegistrationCertificateFormat.JWT,
            value = "header.payload.signature",
            issuedAt = Instant.parse("2026-10-30T11:00:00Z"),
            status = status,
            revokedAt = revokedAt,
        )
}
