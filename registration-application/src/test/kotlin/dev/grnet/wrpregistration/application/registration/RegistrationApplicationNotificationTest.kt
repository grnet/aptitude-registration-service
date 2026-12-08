package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.EventJournal
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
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
        private val applicationRepository: RegistrationApplicationRepository,
        private val entityRegisterUpdater: EntityRegisterUpdater,
        private val eventJournal: EventJournal,
        private val transactionTemplate: TransactionTemplate,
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

        @Test
        fun `a pending application is accepted after the delay and emailed to all verified members`() {
            val organization = organization("org-auto")
            val submitterKeycloakId = UUID.randomUUID()
            val submitter = representative("maria@auto.example", organization, verified = true, submitterKeycloakId)
            val colleague = representative("nikos@auto.example", organization, verified = true)
            val application =
                service
                    .submit(
                        SubmitRegistrationApplicationCommand.Create(
                            representativeKeycloakId = submitterKeycloakId,
                            wrpId = "wrp-auto",
                            data =
                                RegistrationApplicationData(
                                    canonicalJson = """{"identifier":[{"identifier":"wrp-auto"}]}""",
                                    identifiers = setOf("wrp-auto"),
                                ),
                        ),
                    ).application
            val acceptance =
                AutomaticApplicationAcceptance(
                    applicationRepository = applicationRepository,
                    entityRegisterUpdater = entityRegisterUpdater,
                    eventJournal = eventJournal,
                    clock = Clock.fixed(Instant.now().plus(Duration.ofMinutes(10)), ZoneOffset.UTC),
                    acceptAfter = Duration.ofMinutes(5),
                )

            transactionTemplate.executeWithoutResult {
                acceptance.dueApplications().filter { it.id == application.id }.forEach(acceptance::accept)
            }

            assertEquals(
                "accepted",
                jdbcTemplate.queryForObject("SELECT state::text FROM applications WHERE id = ?", String::class.java, application.id),
            )
            assertEquals(
                "automated",
                jdbcTemplate.queryForObject(
                    "SELECT registrar FROM application_transitions WHERE application = ? AND to_state = 'accepted'",
                    String::class.java,
                    application.id,
                ),
            )
            assertEquals(
                setOf(submitter, colleague),
                jdbcTemplate
                    .queryForList(
                        """
                        SELECT n.recipient FROM notifications n
                        JOIN audit_log a ON a.id = n.audit_entry
                        WHERE a.application = ? AND a.action = 'application.accepted'
                        """.trimIndent(),
                        UUID::class.java,
                        application.id,
                    ).toSet(),
            )
        }

        @Test
        fun `a second application for the same WRP replaces the first`() {
            val organization = organization("org-twice")
            val submitterKeycloakId = UUID.randomUUID()
            representative("maria@twice.example", organization, verified = true, submitterKeycloakId)
            val data =
                RegistrationApplicationData(
                    canonicalJson = """{"identifier":[{"identifier":"wrp-twice"}]}""",
                    identifiers = setOf("wrp-twice"),
                )

            fun submit() =
                service
                    .submit(SubmitRegistrationApplicationCommand.Create(submitterKeycloakId, "wrp-twice", data))
                    .application.id

            val first = submit()
            val second = submit()

            assertEquals(
                listOf("withdrawn", "pending"),
                listOf(first, second).map {
                    jdbcTemplate.queryForObject("SELECT state::text FROM applications WHERE id = ?", String::class.java, it)
                },
            )
            assertEquals(
                "Replaced by application $second",
                jdbcTemplate.queryForObject(
                    "SELECT details->>'reason' FROM audit_log WHERE application = ? AND action = 'application.withdrawn'",
                    String::class.java,
                    first,
                ),
            )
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
