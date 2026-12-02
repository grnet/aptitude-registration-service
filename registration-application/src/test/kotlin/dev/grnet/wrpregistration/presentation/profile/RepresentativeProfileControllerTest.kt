package dev.grnet.wrpregistration.presentation.profile

import dev.grnet.wrpregistration.application.profile.RepresentativeProfile
import dev.grnet.wrpregistration.application.profile.RepresentativeProfileService
import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.representatives.Representative
import dev.grnet.wrpregistration.presentation.error.ApiExceptionHandler
import org.junit.jupiter.api.Test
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

@WebMvcTest(RepresentativeProfileController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
)
class RepresentativeProfileControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var profileService: RepresentativeProfileService

        @Test
        fun `returns authenticated representative profile`() {
            val keycloakId = UUID.randomUUID()
            val representativeId = UUID.randomUUID()
            Mockito.`when`(profileService.getProfile(keycloakId)).thenReturn(
                RepresentativeProfile(
                    representative =
                        Representative(
                            internalID = representativeId,
                            keycloakID = keycloakId,
                            email = "maria@example.com",
                            firstName = "Maria",
                            lastName = "Example",
                            createdAt = NOW,
                            updatedAt = NOW,
                            syncedAt = NOW,
                        ),
                    organization = null,
                    applications = emptyList(),
                    controlledRecords = emptyList(),
                ),
            )

            mockMvc
                .perform(
                    get("/api/v1/me")
                        .with(jwt().jwt { it.subject(keycloakId.toString()) }),
                ).andExpect(status().isOk)
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.user.id").value(representativeId.toString()))
                .andExpect(jsonPath("$.user.email").value("maria@example.com"))
                .andExpect(jsonPath("$.user.pendingEmail").doesNotExist())
                .andExpect(jsonPath("$.representative").doesNotExist())
                .andExpect(jsonPath("$.organization").doesNotExist())
                .andExpect(jsonPath("$.applications").isEmpty)
                .andExpect(jsonPath("$.controlledRecords").isEmpty)
        }

        @Test
        fun `profile has the User with their Organization ID and the listed Organization`() {
            val keycloakId = UUID.randomUUID()
            val organization =
                Organization(
                    internalId = UUID.randomUUID(),
                    organizationId = "org-acme",
                    name = "ACME Greece",
                    legalName = "ACME Greece S.A.",
                    createdAt = NOW,
                    updatedAt = NOW,
                )
            Mockito.`when`(profileService.getProfile(keycloakId)).thenReturn(
                profile().copy(
                    organization = organization,
                    organizationEmailDomains = listOf("acme.example"),
                ),
            )

            mockMvc
                .perform(
                    get("/api/v1/me")
                        .with(jwt().jwt { it.subject(keycloakId.toString()) }),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.user.id").value(representativeId.toString()))
                .andExpect(jsonPath("$.user.firstName").value("Maria"))
                .andExpect(jsonPath("$.user.lastName").value("Example"))
                .andExpect(jsonPath("$.user.organizationId").value("org-acme"))
                .andExpect(jsonPath("$.organization.id").value("org-acme"))
                .andExpect(jsonPath("$.organization.name").value("ACME Greece"))
                .andExpect(jsonPath("$.organization.emailDomains[0]").value("acme.example"))
                .andExpect(jsonPath("$.organization.legalName").doesNotExist())
        }

        @Test
        fun `requires authentication`() {
            mockMvc
                .perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(profileService)
        }

        @Test
        fun `unregistered authenticated representative is forbidden`() {
            val keycloakId = UUID.randomUUID()
            Mockito.`when`(profileService.getProfile(keycloakId)).thenThrow(
                RepresentativeNotFound(keycloakId),
            )

            mockMvc
                .perform(
                    get("/api/v1/me")
                        .with(jwt().jwt { it.subject(keycloakId.toString()) }),
                ).andExpect(status().isForbidden)
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:representative-not-registered",
                    ),
                )
        }

        private fun profile(): RepresentativeProfile =
            RepresentativeProfile(
                representative =
                    Representative(
                        internalID = representativeId,
                        keycloakID = keycloakId,
                        email = "maria@example.com",
                        firstName = "Maria",
                        lastName = "Example",
                        createdAt = NOW,
                        updatedAt = NOW,
                        syncedAt = NOW,
                    ),
                organization = null,
                applications = emptyList(),
                controlledRecords = emptyList(),
            )

        private companion object {
            val NOW = Instant.parse("2026-11-02T10:00:00Z")
            val keycloakId = UUID.fromString("719b3e37-8700-4af6-862b-972281099b2b")
            val representativeId = UUID.fromString("5db513bd-ecc8-44fc-9135-86409331dcaa")
        }
    }
