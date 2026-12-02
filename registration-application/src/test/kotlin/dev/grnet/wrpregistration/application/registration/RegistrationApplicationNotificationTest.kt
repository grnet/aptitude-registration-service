package dev.grnet.wrpregistration.application.registration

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

/**
 * Submits and withdraws an application against a real database, and
 * checks the audit entries and the emails waiting in the outbox.
 */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class RegistrationApplicationNotificationTest
    @Autowired
    constructor(
        private val service: RegistrationApplicationService,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        @Test
        fun `submission and withdrawal are logged and emailed to all verified members`() {
            val organization = organization("org-acme")
            val submitterKeycloakId = UUID.randomUUID()
            val submitter = representative("maria@acme.example", organization, verified = true, submitterKeycloakId)
            val colleague = representative("nikos@acme.example", organization, verified = true)
            representative("pending@acme.example", organization, verified = false)
            representative("someone@other.example", organization("org-other"), verified = true)

            val application =
                service
                    .submit(
                        SubmitRegistrationApplicationCommand.Create(
                            representativeKeycloakId = submitterKeycloakId,
                            wrpId = "wrp-acme",
                            data =
                                RegistrationApplicationData(
                                    canonicalJson = """{"identifier":[{"identifier":"wrp-acme"}]}""",
                                    identifiers = setOf("wrp-acme"),
                                ),
                        ),
                    ).application
            service.withdraw(
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = submitterKeycloakId,
                    applicationId = application.id,
                ),
            )

            assertEquals(
                listOf("application.submitted", "application.withdrawn"),
                jdbcTemplate.queryForList(
                    "SELECT action FROM audit_log WHERE application = ? ORDER BY id",
                    String::class.java,
                    application.id,
                ),
            )
            val expectedRecipients = setOf(submitter, colleague)
            listOf("application.submitted", "application.withdrawn").forEach { action ->
                assertEquals(
                    expectedRecipients,
                    jdbcTemplate
                        .queryForList(
                            """
                            SELECT n.recipient FROM notifications n
                            JOIN audit_log a ON a.id = n.audit_entry
                            WHERE a.application = ? AND a.action = ?
                            """.trimIndent(),
                            UUID::class.java,
                            application.id,
                            action,
                        ).toSet(),
                    action,
                )
            }
        }

        private fun organization(organizationId: String): UUID {
            val id = UUID.randomUUID()
            jdbcTemplate.update(
                "INSERT INTO organizations (id, organization_id, name) VALUES (?, ?, ?)",
                id,
                organizationId,
                organizationId,
            )
            return id
        }

        private fun representative(
            email: String,
            organization: UUID,
            verified: Boolean,
            keycloakId: UUID = UUID.randomUUID(),
        ): UUID {
            val id = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO representatives
                    (id, keycloak_id, email, first_name, last_name, email_verified, organization, joined_at)
                VALUES (?, ?, ?, 'First', 'Last', ?, ?, now())
                """.trimIndent(),
                id,
                keycloakId,
                email,
                verified,
                organization,
            )
            return id
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
