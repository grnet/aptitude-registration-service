package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.invitation.OrganizationInvitationService
import dev.grnet.wrpregistration.application.organization.AddressUpdate
import dev.grnet.wrpregistration.application.organization.FieldUpdate
import dev.grnet.wrpregistration.application.organization.InvalidOrganizationUpdate
import dev.grnet.wrpregistration.application.organization.OrganizationAlreadyInUse
import dev.grnet.wrpregistration.application.organization.OrganizationCommands
import dev.grnet.wrpregistration.application.organization.OrganizationDetails
import dev.grnet.wrpregistration.application.organization.OrganizationService
import dev.grnet.wrpregistration.application.organization.RepresentativeNotInOrganization
import dev.grnet.wrpregistration.application.organization.UpdateOrganizationCommand
import dev.grnet.wrpregistration.application.representative.RepresentativeNotFound
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import dev.grnet.wrpregistration.domain.representatives.Representative
import dev.grnet.wrpregistration.domain.representatives.RepresentativeAlreadyToOrganization
import dev.grnet.wrpregistration.presentation.error.ApiExceptionHandler
import org.hamcrest.Matchers.nullValue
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
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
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

        @MockitoBean
        lateinit var organizationInvitationService: OrganizationInvitationService

        @Test
        fun `creates organization for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val organization = createOrganization()
            val expectedCommand =
                OrganizationCommands(
                    representativeKeycloakId = representativeKeycloakId,
                    orgId = "org-acme",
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
                    email = "contact@example.com",
                )

            Mockito
                .`when`(
                    organizationService.create(expectedCommand),
                ).thenReturn(organization)

            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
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
                ).andExpect(status().isCreated)
                .andExpect(
                    header().string(
                        "Location",
                        "/api/v1/organization",
                    ),
                ).andExpect(jsonPath("$.id").value("org-acme"))
                .andExpect(jsonPath("$.name").value("ACME Greece"))
                .andExpect(
                    jsonPath("$.legalName").value("ACME Greece S.A."),
                ).andExpect(
                    jsonPath("$.address.street")
                        .value("Example Street 10"),
                ).andExpect(
                    jsonPath("$.address.city").value("Athens"),
                ).andExpect(
                    jsonPath("$.address.postalCode").value("10558"),
                ).andExpect(
                    jsonPath("$.address.country").value("GR"),
                ).andExpect(
                    jsonPath("$.website")
                        .value("https://example.com"),
                ).andExpect(
                    jsonPath("$.contactEmail")
                        .value("contact@example.com"),
                )

            Mockito.verify(organizationService).create(expectedCommand)
        }

        @Test
        fun `rejects invalid organization request`() {
            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(
                            jwt().jwt {
                                it.subject(UUID.randomUUID().toString())
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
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
                ).andExpect(status().isBadRequest)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `rejects unauthenticated organization creation`() {
            mockMvc
                .perform(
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
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `returns conflict when organization id is already in use`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedCommand =
                OrganizationCommands(
                    representativeKeycloakId = representativeKeycloakId,
                    orgId = "org-acme",
                    name = "ACME Greece",
                )

            Mockito
                .`when`(
                    organizationService.create(expectedCommand),
                ).thenThrow(
                    OrganizationAlreadyInUse("org-acme"),
                )

            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "id": "org-acme",
                              "name": "ACME Greece"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isConflict)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(
                    jsonPath("$.type")
                        .value("urn:problem:organization-id-already-in-use"),
                ).andExpect(
                    jsonPath("$.title")
                        .value("Organization ID is already in use"),
                ).andExpect(jsonPath("$.status").value(409))
                .andExpect(
                    jsonPath("$.detail")
                        .value("Organization ID 'org-acme' is already in use."),
                )
        }

        @Test
        fun `returns forbidden when representative is not registered`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedCommand =
                OrganizationCommands(
                    representativeKeycloakId = representativeKeycloakId,
                    orgId = "org-acme",
                    name = "ACME Greece",
                )

            Mockito
                .`when`(
                    organizationService.create(expectedCommand),
                ).thenThrow(
                    RepresentativeNotFound(representativeKeycloakId),
                )

            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "id": "org-acme",
                              "name": "ACME Greece"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isForbidden)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(
                    jsonPath("$.type")
                        .value("urn:problem:representative-not-registered"),
                ).andExpect(
                    jsonPath("$.title")
                        .value("Representative is not registered"),
                ).andExpect(jsonPath("$.status").value(403))
        }

        @Test
        fun `returns conflict when representative already belongs to organization`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val representativeInternalId =
                UUID.fromString(
                    "13b573d1-8577-4c37-b3d3-c434bd40a28d",
                )
            val expectedCommand =
                OrganizationCommands(
                    representativeKeycloakId = representativeKeycloakId,
                    orgId = "org-acme",
                    name = "ACME Greece",
                )

            Mockito
                .`when`(
                    organizationService.create(expectedCommand),
                ).thenThrow(
                    RepresentativeAlreadyToOrganization(
                        representativeInternalId,
                    ),
                )

            mockMvc
                .perform(
                    post("/api/v1/organizations")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "id": "org-acme",
                              "name": "ACME Greece"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isConflict)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:representative-already-in-organization",
                    ),
                ).andExpect(
                    jsonPath("$.title")
                        .value("Representative already in an Organization"),
                ).andExpect(jsonPath("$.status").value(409))
                .andExpect(
                    jsonPath("$.detail").value(
                        "The representative already belongs to an organization",
                    ),
                )
        }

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
                .andExpect(
                    jsonPath("$.legalName")
                        .value("ACME Greece S.A."),
                ).andExpect(
                    jsonPath("$.address.street")
                        .value("Example Street 10"),
                ).andExpect(
                    jsonPath("$.contactEmail")
                        .value("contact@example.com"),
                ).andExpect(jsonPath("$.members.length()").value(1))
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
        fun `updates organization for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val originalOrganization = createOrganization()
            val updatedOrganization =
                originalOrganization.copy(
                    name = "ACME Greece Updated",
                    legalName = null,
                    address =
                        originalOrganization.address?.copy(
                            city = "Thessaloniki",
                        ),
                )
            val representative =
                createRepresentative(
                    organizationInternalId = originalOrganization.internalId,
                    keycloakId = representativeKeycloakId,
                )
            val expectedCommand =
                UpdateOrganizationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    name =
                        FieldUpdate.Set(
                            "ACME Greece Updated",
                        ),
                    legalName = FieldUpdate.Clear,
                    address =
                        FieldUpdate.Set(
                            AddressUpdate(
                                city =
                                    FieldUpdate.Set(
                                        "Thessaloniki",
                                    ),
                            ),
                        ),
                )
            val updatedDetails =
                OrganizationDetails(
                    organization = updatedOrganization,
                    members = listOf(representative),
                )

            Mockito
                .`when`(
                    organizationService.update(expectedCommand),
                ).thenReturn(updatedDetails)

            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(
                                    representativeKeycloakId.toString(),
                                )
                            },
                        ).contentType(
                            MediaType.parseMediaType(
                                "application/merge-patch+json",
                            ),
                        ).content(
                            """
                            {
                              "name": "ACME Greece Updated",
                              "legalName": null,
                              "address": {
                                "city": "Thessaloniki"
                              }
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isOk)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(jsonPath("$.id").value("org-acme"))
                .andExpect(
                    jsonPath("$.name")
                        .value("ACME Greece Updated"),
                ).andExpect(
                    jsonPath("$.legalName")
                        .value(nullValue()),
                ).andExpect(
                    jsonPath("$.address.street")
                        .value("Example Street 10"),
                ).andExpect(
                    jsonPath("$.address.city")
                        .value("Thessaloniki"),
                ).andExpect(
                    jsonPath("$.members.length()").value(1),
                ).andExpect(
                    jsonPath("$.members[0].email")
                        .value("representative@example.com"),
                )

            Mockito
                .verify(organizationService)
                .update(expectedCommand)
        }

        @Test
        fun `rejects unauthenticated organization update`() {
            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .contentType(
                            MediaType.parseMediaType(
                                "application/merge-patch+json",
                            ),
                        ).content(
                            """
                            {
                              "name": "Updated organization"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `rejects organization update with regular json content type`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )

            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(
                                    representativeKeycloakId.toString(),
                                )
                            },
                        ).contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "name": "Updated organization"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isUnsupportedMediaType)

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `returns bad request when patch field has wrong type`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )

            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(
                                    representativeKeycloakId.toString(),
                                )
                            },
                        ).contentType(
                            MediaType.parseMediaType(
                                "application/merge-patch+json",
                            ),
                        ).content(
                            """
                            {
                              "name": 42
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-organization-patch",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid organization patch",
                    ),
                ).andExpect(jsonPath("$.status").value(400))
                .andExpect(
                    jsonPath("$.detail").value(
                        "Field 'name' must be a string or null",
                    ),
                )

            Mockito.verifyNoInteractions(organizationService)
        }

        @Test
        fun `returns bad request when required field is cleared`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedCommand =
                UpdateOrganizationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    orgId = FieldUpdate.Clear,
                )

            Mockito
                .`when`(
                    organizationService.update(expectedCommand),
                ).thenThrow(
                    InvalidOrganizationUpdate(
                        "id cannot be null",
                    ),
                )

            mockMvc
                .perform(
                    patch("/api/v1/organization")
                        .with(
                            jwt().jwt {
                                it.subject(
                                    representativeKeycloakId.toString(),
                                )
                            },
                        ).contentType(
                            MediaType.parseMediaType(
                                "application/merge-patch+json",
                            ),
                        ).content(
                            """
                            {
                              "id": null
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-organization-patch",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid organization patch",
                    ),
                ).andExpect(jsonPath("$.status").value(400))
                .andExpect(
                    jsonPath("$.detail").value(
                        "id cannot be null",
                    ),
                )

            Mockito
                .verify(organizationService)
                .update(expectedCommand)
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
    }
