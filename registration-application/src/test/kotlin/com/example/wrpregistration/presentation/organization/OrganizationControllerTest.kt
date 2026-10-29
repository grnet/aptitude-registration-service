package com.example.wrpregistration.presentation.organization

import com.example.wrpregistration.application.organization.OrganizationCommands
import com.example.wrpregistration.application.organization.OrganizationDetails
import com.example.wrpregistration.application.organization.OrganizationService
import com.example.wrpregistration.application.organization.RepresentativeNotInOrganization
import com.example.wrpregistration.configuration.SecurityConfiguration
import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.organization.PostalAddress
import com.example.wrpregistration.application.organization.OrganizationAlreadyInUse
import com.example.wrpregistration.application.organization.RepresentativeNotFound
import com.example.wrpregistration.domain.representatives.Representative
import com.example.wrpregistration.domain.representatives.RepresentativeAlreadyToOrganization
import com.example.wrpregistration.presentation.error.ApiExceptionHandler
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
@WebMvcTest(OrganizationController::class)
@Import(SecurityConfiguration::class, ApiExceptionHandler::class)
class OrganizationControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
) {

    @MockitoBean
    lateinit var organizationService: OrganizationService

    @Test
    fun `creates organization for authenticated representative`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )
        val organization = createOrganization()
        val expectedCommand = OrganizationCommands(
            representativeKeycloakId = representativeKeycloakId,
            orgId = "org-acme",
            name = "ACME Greece",
            legalName = "ACME Greece S.A.",
            address = PostalAddress(
                street = "Example Street 10",
                city = "Athens",
                postalCode = "10558",
                country = "GR",
            ),
            website = "https://example.com",
            email = "contact@example.com",
        )

        Mockito.`when`(
            organizationService.create(expectedCommand),
        ).thenReturn(organization)

        mockMvc.perform(
            post("/api/v1/organizations")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "id": "org-acme",
                      "name": "ACME Greece",
                      "legalName": "ACME Greece S.A.",
                      "address": {
                        "street": "Example Street 10",
                        "city": "Athens",
                        "postalCode": "10558",
                        "country": "GR"
                      },
                      "website": "https://example.com",
                      "contactEmail": "contact@example.com"
                    }
                    """.trimIndent(),
                ),
        )
            .andExpect(status().isCreated)
            .andExpect(
                header().string(
                    "Location",
                    "/api/v1/organization",
                ),
            )
            .andExpect(jsonPath("$.id").value("org-acme"))
            .andExpect(jsonPath("$.name").value("ACME Greece"))
            .andExpect(
                jsonPath("$.legalName").value("ACME Greece S.A."),
            )
            .andExpect(
                jsonPath("$.address.street")
                    .value("Example Street 10"),
            )
            .andExpect(
                jsonPath("$.address.city").value("Athens"),
            )
            .andExpect(
                jsonPath("$.address.postalCode").value("10558"),
            )
            .andExpect(
                jsonPath("$.address.country").value("GR"),
            )
            .andExpect(
                jsonPath("$.website")
                    .value("https://example.com"),
            )
            .andExpect(
                jsonPath("$.contactEmail")
                    .value("contact@example.com"),
            )

        Mockito.verify(organizationService).create(expectedCommand)
    }

    @Test
    fun `rejects invalid organization request`() {
        mockMvc.perform(
            post("/api/v1/organizations")
                .with(
                    jwt().jwt {
                        it.subject(UUID.randomUUID().toString())
                    },
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "id": "",
                      "name": "",
                      "website": "not-a-url",
                      "contactEmail": "not-an-email",
                      "address": {
                        "country": "gr"
                      }
                    }
                    """.trimIndent(),
                ),
        )
            .andExpect(status().isBadRequest)

        Mockito.verifyNoInteractions(organizationService)
    }

    @Test
    fun `rejects unauthenticated organization creation`() {
        mockMvc.perform(
            post("/api/v1/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "id": "org-acme",
                      "name": "ACME Greece"
                    }
                    """.trimIndent(),
                ),
        )
            .andExpect(status().isUnauthorized)

        Mockito.verifyNoInteractions(organizationService)
    }

    @Test
    fun `returns conflict when organization id is already in use`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )
        val expectedCommand = OrganizationCommands(
            representativeKeycloakId = representativeKeycloakId,
            orgId = "org-acme",
            name = "ACME Greece",
        )

        Mockito.`when`(
            organizationService.create(expectedCommand),
        ).thenThrow(
            OrganizationAlreadyInUse("org-acme"),
        )

        mockMvc.perform(
            post("/api/v1/organizations")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {
                  "id": "org-acme",
                  "name": "ACME Greece"
                }
                """.trimIndent(),
                ),
        )
            .andExpect(status().isConflict)
            .andExpect(
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
            )
            .andExpect(
                jsonPath("$.type")
                    .value("urn:problem:organization-id-already-in-use"),
            )
            .andExpect(
                jsonPath("$.title")
                    .value("Organization ID is already in use"),
            )
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(
                jsonPath("$.detail")
                    .value("Organization ID 'org-acme' is already in use."),
            )
    }

    @Test
    fun `returns forbidden when representative is not registered`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )
        val expectedCommand = OrganizationCommands(
            representativeKeycloakId = representativeKeycloakId,
            orgId = "org-acme",
            name = "ACME Greece",
        )

        Mockito.`when`(
            organizationService.create(expectedCommand),
        ).thenThrow(
            RepresentativeNotFound(representativeKeycloakId),
        )

        mockMvc.perform(
            post("/api/v1/organizations")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {
                  "id": "org-acme",
                  "name": "ACME Greece"
                }
                """.trimIndent(),
                ),
        )
            .andExpect(status().isForbidden)
            .andExpect(
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
            )
            .andExpect(
                jsonPath("$.type")
                    .value("urn:problem:representative-not-registered"),
            )
            .andExpect(
                jsonPath("$.title")
                    .value("Representative is not registered"),
            )
            .andExpect(jsonPath("$.status").value(403))
    }

    @Test
    fun `returns conflict when representative already belongs to organization`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )
        val representativeInternalId = UUID.fromString(
            "13b573d1-8577-4c37-b3d3-c434bd40a28d",
        )
        val expectedCommand = OrganizationCommands(
            representativeKeycloakId = representativeKeycloakId,
            orgId = "org-acme",
            name = "ACME Greece",
        )

        Mockito.`when`(
            organizationService.create(expectedCommand),
        ).thenThrow(
            RepresentativeAlreadyToOrganization(
                representativeInternalId,
            ),
        )

        mockMvc.perform(
            post("/api/v1/organizations")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "id": "org-acme",
                      "name": "ACME Greece"
                    }
                    """.trimIndent(),
                ),
        )
            .andExpect(status().isConflict)
            .andExpect(
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
            )
            .andExpect(
                jsonPath("$.type").value(
                    "urn:problem:representative-already-in-organization",
                ),
            )
            .andExpect(
                jsonPath("$.title")
                    .value("Representative already in an Organization"),
            )
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(
                jsonPath("$.detail").value(
                    "The representative already belongs to an organization",
                ),
            )
    }

    @Test
    fun `returns organization and members for authenticated representative`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )
        val organization = createOrganization()
        val representative = createRepresentative(
            organizationInternalId = organization.internalId,
            keycloakId = representativeKeycloakId,
        )
        val details = OrganizationDetails(
            organization = organization,
            members = listOf(representative),
        )

        Mockito.`when`(
            organizationService.getOrgDetailsForRepresentative(
                representativeKeycloakId,
            ),
        ).thenReturn(details)

        mockMvc.perform(
            get("/api/v1/organization")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                ),
        )
            .andExpect(status().isOk)
            .andExpect(
                content().contentType(MediaType.APPLICATION_JSON),
            )
            .andExpect(jsonPath("$.id").value("org-acme"))
            .andExpect(jsonPath("$.name").value("ACME Greece"))
            .andExpect(
                jsonPath("$.legalName")
                    .value("ACME Greece S.A."),
            )
            .andExpect(
                jsonPath("$.address.street")
                    .value("Example Street 10"),
            )
            .andExpect(
                jsonPath("$.contactEmail")
                    .value("contact@example.com"),
            )
            .andExpect(jsonPath("$.members.length()").value(1))
            .andExpect(
                jsonPath("$.members[0].id")
                    .value(representative.internalID.toString()),
            )
            .andExpect(
                jsonPath("$.members[0].firstName")
                    .value("Maria"),
            )
            .andExpect(
                jsonPath("$.members[0].lastName")
                    .value("Example"),
            )
            .andExpect(
                jsonPath("$.members[0].email")
                    .value("representative@example.com"),
            )
            .andExpect(
                jsonPath("$.members[0].active")
                    .value(true),
            )

        Mockito.verify(organizationService)
            .getOrgDetailsForRepresentative(
                representativeKeycloakId,
            )
    }

    @Test
    fun `returns not found when representative has no organization`() {
        val representativeKeycloakId = UUID.fromString(
            "b86f2680-6b7c-4830-9025-0358724ab12f",
        )

        Mockito.`when`(
            organizationService.getOrgDetailsForRepresentative(
                representativeKeycloakId,
            ),
        ).thenThrow(
            RepresentativeNotInOrganization(
                representativeKeycloakId,
            ),
        )

        mockMvc.perform(
            get("/api/v1/organization")
                .with(
                    jwt().jwt {
                        it.subject(representativeKeycloakId.toString())
                    },
                ),
        )
            .andExpect(status().isNotFound)
            .andExpect(
                content().contentType(
                    MediaType.APPLICATION_PROBLEM_JSON,
                ),
            )
            .andExpect(
                jsonPath("$.type").value(
                    "urn:problem:representative-not-in-organization",
                ),
            )
            .andExpect(
                jsonPath("$.title").value(
                    "Representative does not belong to an organization",
                ),
            )
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(
                jsonPath("$.detail").value(
                    "The representative does not belong to an organization.",
                ),
            )
    }

    @Test
    fun `rejects unauthenticated organization lookup`() {
        mockMvc.perform(
            get("/api/v1/organization"),
        )
            .andExpect(status().isUnauthorized)

        Mockito.verifyNoInteractions(organizationService)
    }

    private fun createOrganization(): Organization {
        val createdAt = Instant.parse("2026-10-21T12:00:00Z")

        return Organization(
            internalId = UUID.fromString(
                "13b573d1-8577-4c37-b3d3-c434bd40a28d",
            ),
            organizationId = "org-acme",
            name = "ACME Greece",
            legalName = "ACME Greece S.A.",
            address = PostalAddress(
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
        val createdAt = Instant.parse(
            "2026-10-21T11:00:00Z",
        )
        val joinedAt = Instant.parse(
            "2026-10-21T12:00:00Z",
        )

        return Representative(
            internalID = UUID.fromString(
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
}
