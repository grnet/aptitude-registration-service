package dev.grnet.wrpregistration.presentation.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordAccessDenied
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordService
import dev.grnet.wrpregistration.application.record.ListControlledRegistrationRecordsQuery
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.presentation.error.ApiExceptionHandler
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.util.UUID

@WebMvcTest(ControlledRegistrationRecordController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
)
class ControlledRegistrationRecordControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var controlledRegistrationRecordService:
            ControlledRegistrationRecordService

        @Test
        fun `lists controlled records for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedQuery =
                ListControlledRegistrationRecordsQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    limit = 20,
                    offset = 5,
                )
            val publishedAt = Instant.parse("2026-10-30T10:00:00Z")
            val revokedAt = Instant.parse("2026-10-31T10:00:00Z")
            Mockito
                .`when`(
                    controlledRegistrationRecordService.list(expectedQuery),
                ).thenReturn(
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
                                            RegistrationCertificate(
                                                intendedUseIdentifier = "use-payment",
                                                certificateIdentifier =
                                                    "certificate-1",
                                                format =
                                                    RegistrationCertificateFormat.JWT,
                                                value = "header.payload.signature",
                                                issuedAt = publishedAt,
                                                status =
                                                    RegistrationCertificateStatus.REVOKED,
                                                revokedAt = revokedAt,
                                            ),
                                        ),
                                    publishedAt = publishedAt,
                                    updatedAt = revokedAt,
                                ),
                            ),
                        total = 6,
                        limit = 20,
                        offset = 5,
                    ),
                )

            mockMvc
                .perform(
                    get("/api/v1/organization/records")
                        .param("limit", "20")
                        .param("offset", "5")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isOk)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.limit").value(20))
                .andExpect(jsonPath("$.offset").value(5))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].wrpId").value("wrp-acme"))
                .andExpect(
                    jsonPath("$.items[0].organizationId")
                        .value("org-acme"),
                ).andExpect(
                    jsonPath(
                        "$.items[0].data.identifier[0].identifier",
                    ).value("wrp-acme"),
                ).andExpect(
                    jsonPath("$.items[0].data.legalName")
                        .value("ACME WRP"),
                ).andExpect(
                    jsonPath(
                        "$.items[0].registrationCertificates[0].format",
                    ).value("jwt"),
                ).andExpect(
                    jsonPath(
                        "$.items[0].registrationCertificates[0].status",
                    ).value("revoked"),
                ).andExpect(
                    jsonPath(
                        "$.items[0].registrationCertificates[0].revokedAt",
                    ).value("2026-10-31T10:00:00Z"),
                ).andExpect(
                    jsonPath("$.items[0].organizationInternalId")
                        .doesNotExist(),
                )

            Mockito
                .verify(controlledRegistrationRecordService)
                .list(expectedQuery)
        }

        @Test
        fun `uses default controlled record pagination`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedQuery =
                ListControlledRegistrationRecordsQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    limit = 50,
                    offset = 0,
                )
            Mockito
                .`when`(
                    controlledRegistrationRecordService.list(expectedQuery),
                ).thenReturn(
                    ControlledRegistrationRecordPage(
                        items = emptyList(),
                        total = 0,
                        limit = 50,
                        offset = 0,
                    ),
                )

            mockMvc
                .perform(
                    get("/api/v1/organization/records")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.items").isEmpty)
                .andExpect(jsonPath("$.limit").value(50))
                .andExpect(jsonPath("$.offset").value(0))

            Mockito
                .verify(controlledRegistrationRecordService)
                .list(expectedQuery)
        }

        @Test
        fun `rejects unauthenticated controlled record listing`() {
            mockMvc
                .perform(
                    get("/api/v1/organization/records"),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(
                controlledRegistrationRecordService,
            )
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "limit=0",
                "limit=201",
                "offset=-1",
            ],
        )
        fun `rejects invalid controlled record pagination`(parameter: String) {
            val parts = parameter.split("=", limit = 2)

            mockMvc
                .perform(
                    get("/api/v1/organization/records")
                        .param(parts[0], parts[1])
                        .with(
                            jwt().jwt {
                                it.subject(UUID.randomUUID().toString())
                            },
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-controlled-record-query",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid controlled registration record query",
                    ),
                ).andExpect(jsonPath("$.status").value(400))

            Mockito.verifyNoInteractions(
                controlledRegistrationRecordService,
            )
        }

        @Test
        fun `returns forbidden when representative cannot access records`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedQuery =
                ListControlledRegistrationRecordsQuery(
                    representativeKeycloakId = representativeKeycloakId,
                )
            Mockito
                .`when`(
                    controlledRegistrationRecordService.list(expectedQuery),
                ).thenThrow(
                    ControlledRegistrationRecordAccessDenied(
                        representativeKeycloakId,
                    ),
                )

            mockMvc
                .perform(
                    get("/api/v1/organization/records")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isForbidden)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:" +
                            "controlled-registration-record-access-denied",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Controlled registration record access denied",
                    ),
                ).andExpect(jsonPath("$.status").value(403))

            Mockito
                .verify(controlledRegistrationRecordService)
                .list(expectedQuery)
        }
    }
