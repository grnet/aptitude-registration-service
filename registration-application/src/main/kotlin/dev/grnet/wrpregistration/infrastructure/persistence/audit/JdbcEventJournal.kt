@file:Suppress("ktlint:standard:no-wildcard-imports")

package dev.grnet.wrpregistration.infrastructure.persistence.audit
import dev.grnet.wrpregistration.application.audit.*
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.*

@Repository
class JdbcEventJournal(
    private val jdbc: NamedParameterJdbcTemplate,
) : EventJournal {
    @Transactional(propagation = Propagation.MANDATORY)
    override fun record(
        event: AuditEvent,
        notification: EventNotification?,
    ): Long {
        val actor = event.actor
        val args =
            mapOf(
                "action" to event.action,
                "at" to event.at.atOffset(ZoneOffset.UTC),
                "actorType" to
                    when (actor) {
                        is EventActor.Member -> "representative"
                        is EventActor.Registrar -> "registrar"
                        is EventActor.System -> "system"
                        is EventActor.Anonymous -> "anonymous"
                    },
                "actor" to (actor as? EventActor.Member)?.id,
                "registrar" to (actor as? EventActor.Registrar)?.name,
                "organization" to event.organizationId,
                "representative" to event.representative,
                "application" to event.application,
                "record" to event.record,
                "certificate" to event.certificate,
                "reason" to event.reason,
            )
        val id =
            checkNotNull(
                jdbc.queryForObject(
                    """
                    INSERT INTO audit_log(at,actor_type,actor,registrar,action,organization,
                        representative,application,record,certificate,details)
                    VALUES (:at,CAST(:actorType AS actor_type),:actor,:registrar,:action,
                        :organization,:representative,:application,:record,:certificate,
                        jsonb_strip_nulls(jsonb_build_object('reason',CAST(:reason AS text))))
                    RETURNING id
                    """.trimIndent(),
                    args,
                    Long::class.java,
                ),
            )
        if (notification != null) {
            require(notification.onlyRecipient != null || event.organizationId != null)
            jdbc.update(
                """
                INSERT INTO notifications(audit_entry,recipient,template,subject,body,code,
                created_at,next_attempt_at)
                SELECT :event,id,:template,:subject,:body,:code,:at,:at
                FROM representatives
                WHERE (CAST(:only AS uuid) IS NOT NULL AND id=CAST(:only AS uuid))
                   OR (CAST(:only AS uuid) IS NULL
                   AND organization=CAST(:organization AS uuid) AND email_verified
                   AND (CAST(:exclude AS uuid) IS NULL OR id<>CAST(:exclude AS uuid)))
                ON CONFLICT(audit_entry,recipient) DO NOTHING
                """.trimIndent(),
                mapOf(
                    "event" to id,
                    "template" to event.action,
                    "subject" to notification.subject,
                    "body" to notification.body,
                    "code" to notification.code,
                    "at" to event.at.atOffset(ZoneOffset.UTC),
                    "only" to notification.onlyRecipient,
                    "exclude" to notification.excludeRecipient,
                    "organization" to event.organizationId,
                ),
            )
        }
        return id
    }

    @Transactional(readOnly = true)
    override fun list(
        organizationId: UUID?,
        beforeId: Long?,
        limit: Int,
    ): List<AuditEntry> {
        require(limit in 1..200)
        return jdbc.query(
            """
            SELECT *, details->>'reason' AS reason FROM audit_log
            WHERE (CAST(:org AS uuid) IS NULL OR organization=CAST(:org AS uuid))
              AND (CAST(:before AS bigint) IS NULL OR id<CAST(:before AS bigint))
            ORDER BY id DESC LIMIT :limit
            """.trimIndent(),
            mapOf("org" to organizationId, "before" to beforeId, "limit" to limit),
        ) { row, _ ->
            AuditEntry(
                row.getLong("id"),
                AuditEvent(
                    action = row.getString("action"),
                    at = row.getObject("at", OffsetDateTime::class.java).toInstant(),
                    actor =
                        when (row.getString("actor_type")) {
                            "representative" -> EventActor.Member(row.getObject("actor", UUID::class.java))
                            "registrar" -> EventActor.Registrar(row.getString("registrar"))
                            "system" -> EventActor.System
                            "anonymous" -> EventActor.Anonymous
                            else -> error("Unsupported audit actor")
                        },
                    organizationId = row.getObject("organization", UUID::class.java),
                    representative = row.getObject("representative", UUID::class.java),
                    application = row.getObject("application", UUID::class.java),
                    record = row.getObject("record", UUID::class.java),
                    certificate = row.getObject("certificate", UUID::class.java),
                    reason = row.getString("reason"),
                ),
            )
        }
    }
}
