package dev.grnet.wrpregistration.presentation.registration

import dev.grnet.wrpregistration.application.registration.ApplicationAccessDenied
import dev.grnet.wrpregistration.application.registration.GetRegistrationApplicationQuery
import dev.grnet.wrpregistration.application.registration.ListRegistrationApplicationsQuery
import dev.grnet.wrpregistration.application.registration.PublishedRegistrationRecordNotFound
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationData
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationDetails
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationIdentifierMismatch
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationNotFound
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationNotPending
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationPage
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationService
import dev.grnet.wrpregistration.application.registration.RegistrationRecordAlreadyPublished
import dev.grnet.wrpregistration.application.registration.SubmitRegistrationApplicationCommand
import dev.grnet.wrpregistration.application.registration.WithdrawRegistrationApplicationCommand
import dev.grnet.wrpregistration.configuration.SecurityConfiguration
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.util.UUID

@WebMvcTest(RegistrationApplicationController::class)
@Import(
    SecurityConfiguration::class,
    ApiExceptionHandler::class,
    JcsRegistrationApplicationJsonCanonicalizer::class,
)
class RegistrationApplicationControllerTest
    @Autowired
    constructor(
        private val mockMvc: MockMvc,
    ) {
        @MockitoBean
        lateinit var registrationApplicationService: RegistrationApplicationService

        @Test
        fun `submits create application for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val representativeInternalId =
                UUID.fromString(
                    "25fb5a53-9db8-4d30-a970-6242b78bf417",
                )
            val organizationInternalId =
                UUID.fromString(
                    "bfb13784-cab7-4de8-8298-558ee6880400",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedCommand =
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data =
                        RegistrationApplicationData(
                            canonicalJson =
                                "{\"identifier\":[{\"identifier\":\"wrp-acme\"}]}",
                            identifiers = setOf("wrp-acme"),
                        ),
                )
            val application =
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    state = ApplicationState.PENDING,
                    wrpId = "wrp-acme",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Example Representative",
                    createdAt = Instant.parse("2026-10-30T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-30T10:00:00Z"),
                )

            Mockito
                .`when`(
                    registrationApplicationService.submit(expectedCommand),
                ).thenReturn(
                    RegistrationApplicationDetails(
                        application = application,
                        history =
                            listOf(
                                ApplicationTransition(
                                    from = null,
                                    to = ApplicationState.PENDING,
                                    at = application.createdAt,
                                    actor =
                                        ApplicationTransitionActor.Representative(
                                            representativeInternalId,
                                        ),
                                ),
                            ),
                        dataJson = expectedCommand.data.canonicalJson,
                    ),
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "create",
                              "wrpId": "wrp-acme",
                              "data": {
                                "identifier": [
                                  {"identifier": "wrp-acme"}
                                ]
                              }
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isCreated)
                .andExpect(
                    header().string(
                        "Location",
                        "/api/v1/organization/applications/$applicationId",
                    ),
                ).andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(
                    jsonPath("$.id").value(applicationId.toString()),
                ).andExpect(jsonPath("$.intent").value("create"))
                .andExpect(jsonPath("$.state").value("pending"))
                .andExpect(jsonPath("$.wrpId").value("wrp-acme"))
                .andExpect(
                    jsonPath("$.data.identifier[0].identifier")
                        .value("wrp-acme"),
                ).andExpect(jsonPath("$.history.length()").value(1))
                .andExpect(
                    jsonPath("$.history[0].from").value(null),
                ).andExpect(
                    jsonPath("$.history[0].to").value("pending"),
                ).andExpect(
                    jsonPath("$.history[0].by")
                        .value("representative"),
                ).andExpect(
                    jsonPath("$.organizationInternalId").doesNotExist(),
                )

            Mockito
                .verify(registrationApplicationService)
                .submit(expectedCommand)
        }

        @Test
        fun `rejects unauthenticated application submission`() {
            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "revoke",
                              "wrpId": "wrp-acme"
                            }
                            """.trimIndent(),
                        ),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `rejects blank WRP ID in application submission`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "create",
                              "wrpId": " ",
                              "data": {
                                "identifier": [
                                  {"identifier": "wrp-acme"}
                                ]
                              }
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-application-request",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid application request",
                    ),
                ).andExpect(jsonPath("$.status").value(400))

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `rejects data in revoke application submission`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "revoke",
                              "wrpId": "wrp-acme",
                              "data": {}
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-application-request",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid application request",
                    ),
                ).andExpect(jsonPath("$.status").value(400))

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `rejects application data without requested WRP ID`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedCommand =
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data =
                        RegistrationApplicationData(
                            canonicalJson =
                                "{\"identifier\":[{\"identifier\":\"wrp-other\"}]}",
                            identifiers = setOf("wrp-other"),
                        ),
                )
            Mockito
                .`when`(
                    registrationApplicationService.submit(expectedCommand),
                ).thenThrow(
                    RegistrationApplicationIdentifierMismatch("wrp-acme"),
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "create",
                              "wrpId": "wrp-acme",
                              "data": {
                                "identifier": [
                                  {"identifier": "wrp-other"}
                                ]
                              }
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isBadRequest)
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:invalid-application-request",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Invalid application request",
                    ),
                ).andExpect(jsonPath("$.status").value(400))
        }

        @Test
        fun `returns not found for unavailable published record`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val command =
                SubmitRegistrationApplicationCommand.Revoke(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-missing",
                )
            Mockito
                .`when`(
                    registrationApplicationService.submit(command),
                ).thenThrow(
                    PublishedRegistrationRecordNotFound("wrp-missing"),
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "revoke",
                              "wrpId": "wrp-missing"
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isNotFound)
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:published-registration-record-not-found",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Published registration record not found",
                    ),
                ).andExpect(jsonPath("$.status").value(404))
        }

        @Test
        fun `returns conflict when registration record is already published`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val command =
                SubmitRegistrationApplicationCommand.Create(
                    representativeKeycloakId = representativeKeycloakId,
                    wrpId = "wrp-acme",
                    data =
                        RegistrationApplicationData(
                            canonicalJson =
                                "{\"identifier\":[{\"identifier\":\"wrp-acme\"}]}",
                            identifiers = setOf("wrp-acme"),
                        ),
                )
            Mockito
                .`when`(
                    registrationApplicationService.submit(command),
                ).thenThrow(
                    RegistrationRecordAlreadyPublished("wrp-acme"),
                )

            mockMvc
                .perform(
                    post("/api/v1/organization/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {
                              "intent": "create",
                              "wrpId": "wrp-acme",
                              "data": {
                                "identifier": [
                                  {"identifier": "wrp-acme"}
                                ]
                              }
                            }
                            """.trimIndent(),
                        ).with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isConflict)
                .andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:registration-record-already-published",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Registration record already published",
                    ),
                ).andExpect(jsonPath("$.status").value(409))
        }

        @Test
        fun `lists filtered applications for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val representativeInternalId =
                UUID.fromString(
                    "25fb5a53-9db8-4d30-a970-6242b78bf417",
                )
            val organizationInternalId =
                UUID.fromString(
                    "bfb13784-cab7-4de8-8298-558ee6880400",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedQuery =
                ListRegistrationApplicationsQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    state = ApplicationState.PENDING,
                    intent = ApplicationIntent.CREATE,
                    limit = 20,
                    offset = 5,
                )
            val application =
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    state = ApplicationState.PENDING,
                    wrpId = "example-wrp",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Example Representative",
                    createdAt = Instant.parse("2026-10-29T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-29T10:00:00Z"),
                )
            val page =
                RegistrationApplicationPage(
                    items = listOf(application),
                    total = 1,
                    limit = 20,
                    offset = 5,
                )

            Mockito
                .`when`(
                    registrationApplicationService.list(expectedQuery),
                ).thenReturn(page)

            mockMvc
                .perform(
                    get("/api/v1/organization/applications")
                        .param("state", "pending")
                        .param("intent", "create")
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
                ).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.limit").value(20))
                .andExpect(jsonPath("$.offset").value(5))
                .andExpect(
                    jsonPath("$.items[0].id")
                        .value(applicationId.toString()),
                ).andExpect(
                    jsonPath("$.items[0].intent").value("create"),
                ).andExpect(
                    jsonPath("$.items[0].state").value("pending"),
                ).andExpect(
                    jsonPath("$.items[0].organizationInternalId")
                        .doesNotExist(),
                ).andExpect(
                    jsonPath("$.items[0].history").doesNotExist(),
                )

            Mockito.verify(registrationApplicationService).list(expectedQuery)
        }

        @Test
        fun `uses default application list parameters`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val expectedQuery =
                ListRegistrationApplicationsQuery(
                    representativeKeycloakId = representativeKeycloakId,
                )
            val page =
                RegistrationApplicationPage(
                    items = emptyList(),
                    total = 0,
                    limit = 50,
                    offset = 0,
                )

            Mockito
                .`when`(
                    registrationApplicationService.list(expectedQuery),
                ).thenReturn(page)

            mockMvc
                .perform(
                    get("/api/v1/organization/applications")
                        .with(
                            jwt().jwt {
                                it.subject(representativeKeycloakId.toString())
                            },
                        ),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.limit").value(50))
                .andExpect(jsonPath("$.offset").value(0))

            Mockito.verify(registrationApplicationService).list(expectedQuery)
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "state=unknown",
                "intent=unknown",
                "limit=0",
                "limit=201",
                "offset=-1",
            ],
        )
        fun `rejects invalid application list parameters`(parameter: String) {
            val parts = parameter.split("=", limit = 2)

            mockMvc
                .perform(
                    get("/api/v1/organization/applications")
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
                    jsonPath("$.type")
                        .value("urn:problem:invalid-application-query"),
                ).andExpect(jsonPath("$.status").value(400))

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `rejects unauthenticated application listing`() {
            mockMvc
                .perform(
                    get("/api/v1/organization/applications"),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `gets application for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val representativeInternalId =
                UUID.fromString(
                    "25fb5a53-9db8-4d30-a970-6242b78bf417",
                )
            val organizationInternalId =
                UUID.fromString(
                    "bfb13784-cab7-4de8-8298-558ee6880400",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedQuery =
                GetRegistrationApplicationQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )
            val application =
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.EDIT,
                    state = ApplicationState.WITHDRAWN,
                    wrpId = "example-wrp",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Example Representative",
                    createdAt = Instant.parse("2026-10-29T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-30T10:00:00Z"),
                )

            Mockito
                .`when`(
                    registrationApplicationService.get(expectedQuery),
                ).thenReturn(
                    RegistrationApplicationDetails(
                        application = application,
                        history =
                            listOf(
                                ApplicationTransition(
                                    from = null,
                                    to = ApplicationState.PENDING,
                                    at = application.createdAt,
                                    actor =
                                        ApplicationTransitionActor.Representative(
                                            representativeInternalId,
                                        ),
                                ),
                                ApplicationTransition(
                                    from = ApplicationState.PENDING,
                                    to = ApplicationState.WITHDRAWN,
                                    at = application.updatedAt,
                                    actor =
                                        ApplicationTransitionActor.Registrar(
                                            "Registry Officer",
                                        ),
                                ),
                            ),
                        dataJson =
                            """
                            {
                              "identifier": [
                                {"identifier": "example-wrp"}
                              ],
                              "legalName": "Example WRP"
                            }
                            """.trimIndent(),
                    ),
                )

            mockMvc
                .perform(
                    get(
                        "/api/v1/organization/applications/$applicationId",
                    ).with(
                        jwt().jwt {
                            it.subject(representativeKeycloakId.toString())
                        },
                    ),
                ).andExpect(status().isOk)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(
                    jsonPath("$.id").value(applicationId.toString()),
                ).andExpect(jsonPath("$.intent").value("edit"))
                .andExpect(jsonPath("$.state").value("withdrawn"))
                .andExpect(jsonPath("$.wrpId").value("example-wrp"))
                .andExpect(
                    jsonPath("$.data.identifier[0].identifier")
                        .value("example-wrp"),
                ).andExpect(
                    jsonPath("$.data.legalName").value("Example WRP"),
                ).andExpect(jsonPath("$.history.length()").value(2))
                .andExpect(
                    jsonPath("$.history[0].from").value(null),
                ).andExpect(
                    jsonPath("$.history[0].to").value("pending"),
                ).andExpect(
                    jsonPath("$.history[0].at")
                        .value("2026-10-29T10:00:00Z"),
                ).andExpect(
                    jsonPath("$.history[0].by")
                        .value("representative"),
                ).andExpect(
                    jsonPath("$.history[1].from").value("pending"),
                ).andExpect(
                    jsonPath("$.history[1].to").value("withdrawn"),
                ).andExpect(
                    jsonPath("$.history[1].at")
                        .value("2026-10-30T10:00:00Z"),
                ).andExpect(
                    jsonPath("$.history[1].by").value("registrar"),
                ).andExpect(
                    jsonPath("$.organizationInternalId").doesNotExist(),
                )

            Mockito.verify(registrationApplicationService).get(expectedQuery)
        }

        @Test
        fun `omits data when getting revoke application`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "d402d43d-6880-4319-bd62-6cb2504e7c72",
                )
            val expectedQuery =
                GetRegistrationApplicationQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )
            val application =
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId =
                        UUID.fromString(
                            "bfb13784-cab7-4de8-8298-558ee6880400",
                        ),
                    intent = ApplicationIntent.REVOKE,
                    state = ApplicationState.PENDING,
                    wrpId = "example-wrp",
                    submittedByInternalId =
                        UUID.fromString(
                            "25fb5a53-9db8-4d30-a970-6242b78bf417",
                        ),
                    submittedByName = "Example Representative",
                    createdAt = Instant.parse("2026-10-30T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-30T10:00:00Z"),
                )

            Mockito
                .`when`(
                    registrationApplicationService.get(expectedQuery),
                ).thenReturn(
                    RegistrationApplicationDetails(
                        application = application,
                        history = emptyList(),
                        dataJson = null,
                    ),
                )

            mockMvc
                .perform(
                    get(
                        "/api/v1/organization/applications/$applicationId",
                    ).with(
                        jwt().jwt {
                            it.subject(representativeKeycloakId.toString())
                        },
                    ),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.intent").value("revoke"))
                .andExpect(jsonPath("$.data").doesNotExist())

            Mockito.verify(registrationApplicationService).get(expectedQuery)
        }

        @Test
        fun `returns not found when requested application is unavailable`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedQuery =
                GetRegistrationApplicationQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )

            Mockito
                .`when`(
                    registrationApplicationService.get(expectedQuery),
                ).thenThrow(RegistrationApplicationNotFound(applicationId))

            mockMvc
                .perform(
                    get(
                        "/api/v1/organization/applications/$applicationId",
                    ).with(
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
                        "urn:problem:registration-application-not-found",
                    ),
                ).andExpect(jsonPath("$.status").value(404))
        }

        @Test
        fun `returns forbidden when application access is denied`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedQuery =
                GetRegistrationApplicationQuery(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )

            Mockito
                .`when`(
                    registrationApplicationService.get(expectedQuery),
                ).thenThrow(ApplicationAccessDenied(representativeKeycloakId))

            mockMvc
                .perform(
                    get(
                        "/api/v1/organization/applications/$applicationId",
                    ).with(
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
                    jsonPath("$.type")
                        .value("urn:problem:application-access-denied"),
                ).andExpect(jsonPath("$.status").value(403))
        }

        @Test
        fun `rejects unauthenticated application retrieval`() {
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )

            mockMvc
                .perform(
                    get(
                        "/api/v1/organization/applications/$applicationId",
                    ),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `withdraws application for authenticated representative`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val representativeInternalId =
                UUID.fromString(
                    "25fb5a53-9db8-4d30-a970-6242b78bf417",
                )
            val organizationInternalId =
                UUID.fromString(
                    "bfb13784-cab7-4de8-8298-558ee6880400",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val expectedCommand =
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )
            val application =
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    state = ApplicationState.WITHDRAWN,
                    wrpId = "example-wrp",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Example Representative",
                    createdAt = Instant.parse("2026-10-29T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-30T10:00:00Z"),
                )

            Mockito
                .`when`(
                    registrationApplicationService.withdraw(expectedCommand),
                ).thenReturn(application)

            mockMvc
                .perform(
                    post(
                        "/api/v1/organization/applications/" +
                            "$applicationId/withdraw",
                    ).with(
                        jwt().jwt {
                            it.subject(representativeKeycloakId.toString())
                        },
                    ),
                ).andExpect(status().isOk)
                .andExpect(
                    content().contentType(MediaType.APPLICATION_JSON),
                ).andExpect(
                    jsonPath("$.id").value(applicationId.toString()),
                ).andExpect(jsonPath("$.intent").value("create"))
                .andExpect(jsonPath("$.state").value("withdrawn"))
                .andExpect(jsonPath("$.wrpId").value("example-wrp"))
                .andExpect(
                    jsonPath("$.submittedBy")
                        .value(representativeInternalId.toString()),
                ).andExpect(
                    jsonPath("$.submittedByName")
                        .value("Example Representative"),
                ).andExpect(
                    jsonPath("$.createdAt")
                        .value("2026-10-29T10:00:00Z"),
                ).andExpect(
                    jsonPath("$.updatedAt")
                        .value("2026-10-30T10:00:00Z"),
                ).andExpect(
                    jsonPath("$.organizationInternalId").doesNotExist(),
                )

            Mockito
                .verify(
                    registrationApplicationService,
                ).withdraw(expectedCommand)
        }

        @Test
        fun `rejects unauthenticated withdrawal`() {
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )

            mockMvc
                .perform(
                    post(
                        "/api/v1/organization/applications/" +
                            "$applicationId/withdraw",
                    ),
                ).andExpect(status().isUnauthorized)

            Mockito.verifyNoInteractions(registrationApplicationService)
        }

        @Test
        fun `returns forbidden when representative cannot access applications`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val command =
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )

            Mockito
                .`when`(
                    registrationApplicationService.withdraw(command),
                ).thenThrow(
                    ApplicationAccessDenied(representativeKeycloakId),
                )

            mockMvc
                .perform(
                    post(
                        "/api/v1/organization/applications/" +
                            "$applicationId/withdraw",
                    ).with(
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
                    jsonPath("$.type")
                        .value("urn:problem:application-access-denied"),
                ).andExpect(
                    jsonPath("$.title")
                        .value("Application access denied"),
                ).andExpect(jsonPath("$.status").value(403))
        }

        @Test
        fun `returns not found when application is unavailable`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val command =
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )

            Mockito
                .`when`(
                    registrationApplicationService.withdraw(command),
                ).thenThrow(
                    RegistrationApplicationNotFound(applicationId),
                )

            mockMvc
                .perform(
                    post(
                        "/api/v1/organization/applications/" +
                            "$applicationId/withdraw",
                    ).with(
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
                        "urn:problem:registration-application-not-found",
                    ),
                ).andExpect(
                    jsonPath("$.title")
                        .value("Registration application not found"),
                ).andExpect(jsonPath("$.status").value(404))
        }

        @Test
        fun `returns conflict when application is not pending`() {
            val representativeKeycloakId =
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                )
            val applicationId =
                UUID.fromString(
                    "49c62e8c-ad0d-4ef8-924e-30453a3c080f",
                )
            val command =
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = representativeKeycloakId,
                    applicationId = applicationId,
                )

            Mockito
                .`when`(
                    registrationApplicationService.withdraw(command),
                ).thenThrow(
                    RegistrationApplicationNotPending(applicationId),
                )

            mockMvc
                .perform(
                    post(
                        "/api/v1/organization/applications/" +
                            "$applicationId/withdraw",
                    ).with(
                        jwt().jwt {
                            it.subject(representativeKeycloakId.toString())
                        },
                    ),
                ).andExpect(status().isConflict)
                .andExpect(
                    content().contentType(
                        MediaType.APPLICATION_PROBLEM_JSON,
                    ),
                ).andExpect(
                    jsonPath("$.type").value(
                        "urn:problem:registration-application-not-pending",
                    ),
                ).andExpect(
                    jsonPath("$.title").value(
                        "Registration application is not pending",
                    ),
                ).andExpect(jsonPath("$.status").value(409))
        }
    }
