package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.registration.RegistrationApplicationData
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationService
import dev.grnet.wrpregistration.application.registration.SubmitRegistrationApplicationCommand
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import kotlin.test.assertEquals

/** The worker accepts a due application in the background, without any request. */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    properties = [
        "wrp.auto-accept.enabled=true",
        "wrp.auto-accept.after=PT0S",
        "wrp.auto-accept.poll=PT1S",
    ],
)
class AutomaticAcceptanceWorkerTest
    @Autowired
    constructor(
        private val service: RegistrationApplicationService,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @Test
        fun `a submitted application is accepted by the worker`() {
            val organization = UUID.randomUUID()
            jdbcTemplate.update(
                "INSERT INTO organizations (id, organization_id, name) VALUES (?, 'org-worker', 'Worker')",
                organization,
            )
            val keycloakId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO representatives
                    (id, keycloak_id, email, first_name, last_name, email_verified, organization, joined_at)
                VALUES (?, ?, 'maria@worker.example', 'Maria', 'Example', true, ?, now())
                """.trimIndent(),
                UUID.randomUUID(),
                keycloakId,
                organization,
            )

            val application =
                service
                    .submit(
                        SubmitRegistrationApplicationCommand.Create(
                            representativeKeycloakId = keycloakId,
                            wrpId = "wrp-worker",
                            data =
                                RegistrationApplicationData(
                                    canonicalJson = """{"identifier":[{"identifier":"wrp-worker"}]}""",
                                    identifiers = setOf("wrp-worker"),
                                ),
                        ),
                    ).application

            assertEquals("accepted", waitForState(application.id, "accepted"))
        }

        private fun waitForState(
            applicationId: UUID,
            expected: String,
        ): String {
            var state = ""
            repeat(30) {
                state =
                    jdbcTemplate.queryForObject(
                        "SELECT state::text FROM applications WHERE id = ?",
                        String::class.java,
                        applicationId,
                    ) ?: ""
                if (state == expected) return state
                Thread.sleep(500)
            }
            return state
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
