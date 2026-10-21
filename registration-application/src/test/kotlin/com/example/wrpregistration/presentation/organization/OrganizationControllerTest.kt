package com.example.wrpregistration.presentation.organization

import com.example.wrpregistration.application.organization.OrganizationCommands
import com.example.wrpregistration.application.organization.OrganizationService
import com.example.wrpregistration.configuration.SecurityConfiguration
import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.organization.PostalAddress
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(OrganizationController::class)
@Import(SecurityConfiguration::class)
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
}
