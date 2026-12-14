package dev.grnet.wrpregistration.presentation.record

import com.jayway.jsonpath.JsonPath
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.PublicRecordNotFound
import dev.grnet.wrpregistration.application.record.PublicRegisterSearch
import dev.grnet.wrpregistration.application.record.PublicRegisterService
import dev.grnet.wrpregistration.application.record.PublishedRecordPage
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.presentation.error.ApiExceptionHandler
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@WebMvcTest(PublicRegisterController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
    PublicRegisterControllerTest.FixedClock::class,
)
@TestPropertySource(properties = ["wrp.registry-uri=https://register.example.eu/api/v1"])
class PublicRegisterControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var publicRegisterService: PublicRegisterService

        @TestConfiguration
        class FixedClock {
            @Bean
            fun clock(): Clock = Clock.fixed(NOW, ZoneOffset.UTC)
        }

        @Test
        fun `returns the published record of a WRP without login`() {
            Mockito
                .`when`(publicRegisterService.get("VATEL-123"))
                .thenReturn(record())

            mockMvc
                .perform(get("/api/v1/wrp/VATEL-123"))
                .andExpect(status().isOk)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.iss").value("https://register.example.eu/api/v1"))
                .andExpect(jsonPath("$.iat").value(NOW.epochSecond))
                .andExpect(jsonPath("$.data.legalPerson.legalName[0]").value("Example Bank S.A."))
                .andExpect(jsonPath("$.data.oeId").value("VATEL-123"))
                .andExpect(jsonPath("$.data.organizationId").value("org-example"))
                .andExpect(jsonPath("$.data.registrationCertificates[0].certificateType").value("WRPRC"))
                .andExpect(
                    jsonPath("$.data.registrationCertificates[0].intendedUseIdentifier")
                        .value("iu-account-opening"),
                ).andExpect(jsonPath("$.data.registrationCertificates[0].status").value("valid"))
                .andExpect(jsonPath("$.data.registrationCertificates[0].revokedAt").doesNotExist())
        }

        @Test
        fun `the postal address is not published`() {
            Mockito
                .`when`(publicRegisterService.get("VATEL-123"))
                .thenReturn(record())

            mockMvc
                .perform(get("/api/v1/wrp/VATEL-123"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.data.postalAddress").doesNotExist())
                .andExpect(jsonPath("$.data.country").value("EL"))
        }

        @Test
        fun `an unknown or revoked WRP is not found`() {
            Mockito
                .`when`(publicRegisterService.get("VATEL-404"))
                .thenThrow(PublicRecordNotFound("VATEL-404"))

            mockMvc
                .perform(get("/api/v1/wrp/VATEL-404"))
                .andExpect(status().isNotFound)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Requested Wallet-Relying Party was not found."))
        }

        @Test
        fun `signed answers are not offered yet`() {
            mockMvc
                .perform(
                    get("/api/v1/wrp/VATEL-123")
                        .accept(MediaType.parseMediaType("application/jwt")),
                ).andExpect(status().isNotAcceptable)
        }

        @Test
        fun `searches the published WRPs with the given filters`() {
            Mockito
                .`when`(
                    publicRegisterService.search(
                        PublicRegisterSearch(
                            legalName = "bank",
                            isIntermediary = false,
                            providesAttestation = "{\"format\":\"dc+sd-jwt\"}",
                            text = "account",
                            country = "EL",
                            limit = 1,
                        ),
                    ),
                ).thenReturn(PublishedRecordPage(listOf(record()), nextAfterWrpId = "VATEL-123"))

            val result =
                mockMvc
                    .perform(
                        get("/api/v1/wrp")
                            .param("legalname", "bank")
                            .param("isintermediary", "false")
                            .param("providesattestation", "{\"format\": \"dc+sd-jwt\"}")
                            .param("q", "account")
                            .param("country", "EL")
                            .param("identifier", "")
                            .param("limit", "1"),
                    ).andExpect(status().isOk)
                    .andExpect(jsonPath("$.iss").value("https://register.example.eu/api/v1"))
                    .andExpect(jsonPath("$.iat").value(NOW.epochSecond))
                    .andExpect(jsonPath("$.data[0].oeId").value("VATEL-123"))
                    .andExpect(jsonPath("$.data[0].postalAddress").doesNotExist())
                    .andExpect(jsonPath("$.pagination.has_next_page").value(true))
                    .andExpect(jsonPath("$.pagination.next_cursor").isString)
                    .andReturn()

            val cursor = assertNotNull(result.response.getHeader("X-Next-Cursor"))
            assertEquals(JsonPath.read<String>(result.response.contentAsString, "$.pagination.next_cursor"), cursor)

            Mockito
                .`when`(publicRegisterService.search(PublicRegisterSearch(afterWrpId = "VATEL-123")))
                .thenReturn(PublishedRecordPage(emptyList(), nextAfterWrpId = null))

            mockMvc
                .perform(get("/api/v1/wrp").param("cursor", cursor))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.data").isEmpty)
                .andExpect(jsonPath("$.pagination.has_next_page").value(false))
                .andExpect(jsonPath("$.pagination.next_cursor").doesNotExist())
                .andExpect(header().doesNotExist("X-Next-Cursor"))
        }

        @Test
        fun `a limit above the maximum is lowered to it`() {
            Mockito
                .`when`(publicRegisterService.search(PublicRegisterSearch(limit = 200)))
                .thenReturn(PublishedRecordPage(emptyList(), nextAfterWrpId = null))

            mockMvc
                .perform(get("/api/v1/wrp").param("limit", "5000"))
                .andExpect(status().isOk)
        }

        @ParameterizedTest
        @CsvSource(
            "limit, 0, limit must be a positive integer",
            "isintermediary, yes, isintermediary must be true or false",
            "country, Greece, country must be two capital letters or EU",
            "cursor, not-a-cursor, Invalid cursor",
            "providesattestation, dc+sd-jwt, providesattestation must be a JSON Credential object",
            "claimpath, family_name, The claimpath filter is not supported yet",
            "credentialmeta, pid, The credentialmeta filter is not supported yet",
        )
        fun `a search with an invalid parameter is refused`(
            name: String,
            value: String,
            message: String,
        ) {
            mockMvc
                .perform(get("/api/v1/wrp").param(name, value))
                .andExpect(status().isBadRequest)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value(message))
        }

        private fun record(): ControlledRegistrationRecord =
            ControlledRegistrationRecord(
                wrpId = "VATEL-123",
                organizationId = "org-example",
                dataJson =
                    """
                    {
                      "legalPerson": {"legalName": ["Example Bank S.A."]},
                      "identifier": [
                        {"identifier": "VATEL-123", "type": "http://data.europa.eu/eudi/id/VATIN"}
                      ],
                      "postalAddress": ["7, Example Street, Athens"],
                      "country": "EL",
                      "intendedUse": [
                        {"intendedUseIdentifier": "iu-account-opening", "createdAt": "2026-12-01"}
                      ]
                    }
                    """.trimIndent(),
                registrationCertificates =
                    listOf(
                        RegistrationCertificate(
                            intendedUseIdentifier = "iu-account-opening",
                            certificateIdentifier = "certificate-1",
                            format = RegistrationCertificateFormat.JWT,
                            value = "eyJhbGciOiJFUzI1NiJ9.e30.c2ln",
                            issuedAt = Instant.parse("2026-12-01T10:00:00Z"),
                            status = RegistrationCertificateStatus.VALID,
                            revokedAt = null,
                        ),
                    ),
                publishedAt = Instant.parse("2026-12-01T10:00:00Z"),
                updatedAt = Instant.parse("2026-12-01T10:00:00Z"),
            )

        private companion object {
            val NOW: Instant = Instant.parse("2026-12-14T12:00:00Z")
        }
    }
