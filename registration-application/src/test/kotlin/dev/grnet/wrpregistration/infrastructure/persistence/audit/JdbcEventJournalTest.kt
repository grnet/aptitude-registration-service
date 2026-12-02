package dev.grnet.wrpregistration.infrastructure.persistence.audit

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventNotification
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
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcEventJournalTest
    @Autowired
    constructor(
        private val journal: JdbcEventJournal,
        private val jdbcTemplate: JdbcTemplate,
        private val transactionTemplate: TransactionTemplate,
    ) {
        @Test
        fun `organization notification goes to the other verified members only`() {
            val organization = organization("org-acme")
            val otherOrganization = organization("org-other")
            val newMember = representative("new@acme.example", organization, verified = true)
            val colleague = representative("colleague@acme.example", organization, verified = true)
            representative("unverified@acme.example", organization, verified = false)
            representative("someone@other.example", otherOrganization, verified = true)

            val auditEntry =
                transactionTemplate.execute {
                    journal.record(
                        AuditEvent(
                            action = "organization.member_joined",
                            at = Instant.parse("2026-12-01T10:00:00Z"),
                            actor = EventActor.Member(newMember),
                            organizationId = organization,
                            representative = newMember,
                        ),
                        EventNotification(
                            subject = "New member of ACME",
                            body = "New Member (new@acme.example) is now a member of ACME.",
                            excludeRecipient = newMember,
                        ),
                    )
                }

            val recipients =
                jdbcTemplate.queryForList(
                    "SELECT recipient FROM notifications WHERE audit_entry = ?",
                    UUID::class.java,
                    auditEntry,
                )
            assertEquals(listOf(colleague), recipients)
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
        ): UUID {
            val id = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO representatives
                    (id, keycloak_id, email, first_name, last_name, email_verified, organization, joined_at)
                VALUES (?, ?, ?, 'First', 'Last', ?, ?, now())
                """.trimIndent(),
                id,
                UUID.randomUUID(),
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
