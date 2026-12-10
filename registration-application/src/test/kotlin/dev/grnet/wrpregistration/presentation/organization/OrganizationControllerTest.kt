package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.FieldUpdate
import dev.grnet.wrpregistration.application.organization.OrganizationDetails
import dev.grnet.wrpregistration.application.organization.OrganizationService
import dev.grnet.wrpregistration.application.organization.RepresentativeNotInOrganization
import dev.grnet.wrpregistration.application.organization.UpdateOrganizationCommand
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.util.UUID

@WebMvcTest(OrganizationController::class)
@Import(SecurityConfiguration::class, ApiExceptionHandler::class)
class OrganizationControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var organizationService: OrganizationService

        @Test
        fun `returns organization and members for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val organization = createOrganization()
            val representative =
                createRepresentative(
                    organizationInternalId = organization.internalId,
                    keycloakId = representativeKeycloakId,
                )
            val details =
                OrganizationDetails(
                    organization = organization,
                    emailDomains = listOf("acme.example", "acme.gr"),
                    members = listOf(representative),
                )

            Mockito
                .`when`(
                    organizationService.getOrgDetailsForRepresentative(
                        representativeKeycloakId,
                    ),
                ).thenReturn(details)

            mockMvc
                .perform(
                    get("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isOk)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(jsonPath("$.id").value("org-acme"))
                .andExpect(jsonPath("$.name").value("ACME Greece"))
                .andExpect(jsonPath("$.emailDomains[0]").value("acme.example"))
                .andExpect(jsonPath("$.emailDomains[1]").value("acme.gr"))
                .andExpect(jsonPath("$.legalName").value("ACME Greece S.A."))
                .andExpect(jsonPath("$.address.street").value("Example Street 10"))
                .andExpect(jsonPath("$.address.country").value("GR"))
                .andExpect(jsonPath("$.website").value("https://example.com"))
                .andExpect(jsonPath("$.contactEmail").value("contact@example.com"))
                .andExpect(jsonPath("$.members.length()").value(1))
                .andExpect(
                    jsonPath("$.members[0].id")
                        .value(representative.internalID.toString()),
                ).andExpect(
                    jsonPath("$.members[0].firstName")
                        .value("Maria"),
                ).andExpect(
                    jsonPath("$.members[0].lastName")
                        .value("Example"),
                ).andExpect(
                    jsonPath("$.members[0].email")
                        .value("representative@example.com"),
                ).andExpect(
                    jsonPath("$.members[0].active")
                        .value(true),
                )

            Mockito
                .verify(organizationService)
                .getOrgDetailsForRepresentative(
                    representativeKeycloakId,
                )
        }

        @Test
        fun `returns not found when representative has no organization`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )

            Mockito
                .`when`(
                    organizationService.getOrgDetailsForRepresentative(
                        representativeKeycloakId,
                    ),
                ).thenThrow(
                    RepresentativeNotInOrganization(
                        representativeKeycloakId,
                    ),
                )

            mockMvc
                .perform(
                    get("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isNotFound)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:representative-not-in-organization",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Representative does not belong to an organization",
                    ),
                ).andExpect(jsonPath("$.status").value(404))
                .andExpect(
                    jsonPath("$.detail").value(
                        "The representative does not belong to an organization.",
                    ),
                )
        }

        @Test
        fun `rejects unauthenticated organization lookup`() {
            mockMvc
                .perform(
                    get("/api/v1/organization"),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `edits the details of the User's own Organization`() {
            val keycloakId = UUID.fromString("b86f2680-6b7c-4830-9025-0358724ab12f")
            val organization = createOrganization().copy(legalName = "ACME Greece Single Member S.A.", website = null)
            val details =
                OrganizationDetails(
                    organization = organization,
                    emailDomains = listOf("acme.gr"),
                    members = emptyList(),
                )
            val command =
                UpdateOrganizationCommand(
                    representativeKeycloakId = keycloakId,
                    legalName = FieldUpdate.Set("ACME Greece Single Member S.A."),
                    website = FieldUpdate.Clear,
                )
            Mockito.`when`(organizationService.update(command)).thenReturn(details)

            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(jwt().jwt { it.subject(keycloakId.toString()) })
                        .contentType(MERGE_PATCH)
                        .content("""{"legalName": "ACME Greece Single Member S.A.", "website": null}"""),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value("org-acme"))
                .andExpect(jsonPath("$.legalName").value("ACME Greece Single Member S.A."))
                .andExpect(jsonPath("$.website").doesNotExist())
                .andExpect(jsonPath("$.contactEmail").value("contact@example.com"))

            Mockito.verify(organizationService).update(command)
        }

        @Test
        fun `the ID and the name of the Organization are not edited`() {
            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(jwt().jwt { it.subject(UUID.randomUUID().toString()) })
                        .contentType(MERGE_PATCH)
                        .content("""{"name": "ACME", "website": "https://acme.example"}"""),
                ).andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.type").value("urn:problem:invalid-organization-patch"))
                .andExpect(
                    jsonPath("$.detail")
                        .value("Field 'name' cannot be edited: it comes from the list of APTITUDE Organizations"),
                )

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `an edit needs a merge patch and a logged-in User`() {
            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(jwt().jwt { it.subject(UUID.randomUUID().toString()) })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"website": "https://acme.example"}"""),
                ).andExpect(status().isUnsupportedMediaType)
            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .contentType(MERGE_PATCH)
                        .content("""{"website": "https://acme.example"}"""),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `Organizations are not created or invited through the API`() {
            val user = jwt().jwt { it.subject(UUID.randomUUID().toString()) }

            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"id": "org-acme", "name": "ACME Greece"}"""),
                ).andExpect(status().isNotFound)
            mockMvc
                .perform(
                    post("/api/v1/organization/invitations")
                        .with(user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"email": "colleague@example.com"}"""),
                ).andExpect(status().isNotFound)

            Mockito.verifyNoInteractions(organizationService)
        }

        private fun createOrganization(): Organization {
            val createdAt = Instant.parse("2026-10-21T12:00:00Z")

            return Organization(
                internalId =
                    UUID.fromString(
                        "13b573d1-8577-4c37-b3d3-c434bd40a28d",
                    ),
                organizationId = "org-acme",
                name = "ACME Greece",
                legalName = "ACME Greece S.A.",
                address =
                    PostalAddress(
                        street = "Example Street 10",
                        city = "Athens",
                        postalCode = "10558",
                        country = "GR",
                    ),
                website = "https://example.com",
                contactEmail = "contact@example.com",
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        }

        private fun createRepresentative(
            organizationInternalId: UUID,
            keycloakId: UUID,
        ): Representative {
            val createdAt =
                Instant.parse(
                    "2026-10-21T11:00:00Z",
                )
            val joinedAt =
                Instant.parse(
                    "2026-10-21T12:00:00Z",
                )

            return Representative(
                internalID =
                    UUID.fromString(
                        "461d58bc-830d-45ad-b81d-e060fb545135",
                    ),
                keycloakID = keycloakId,
                email = "representative@example.com",
                firstName = "Maria",
                lastName = "Example",
                active = true,
                orgInternalId = organizationInternalId,
                joinedAt = joinedAt,
                createdAt = createdAt,
                updatedAt = joinedAt,
                syncedAt = joinedAt,
            )
        }

        private companion object {
            val MERGE_PATCH: MediaType = MediaType.parseMediaType("application/merge-patch+json")
        }
    }
