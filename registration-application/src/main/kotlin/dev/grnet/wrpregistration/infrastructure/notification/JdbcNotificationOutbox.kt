@file:Suppress("ktlint:standard:no-wildcard-imports")

package dev.grnet.wrpregistration.infrastructure.notification
import dev.grnet.wrpregistration.application.notification.NotificationOutbox
import dev.grnet.wrpregistration.application.notification.PendingNotification
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.*

@Repository
class JdbcNotificationOutbox(
    private val jdbc: NamedParameterJdbcTemplate,
) : NotificationOutbox {
    @Transactional
    override fun claim(
        now: Instant,
        lease: UUID,
        until: Instant,
        limit: Int,
    ): List<PendingNotification> {
        val args =
            mapOf(
                "now" to now.atOffset(ZoneOffset.UTC),
                "until" to until.atOffset(ZoneOffset.UTC),
                "lease" to lease,
                "limit" to limit,
            )
        jdbc.update(
            """
            UPDATE notifications n SET finished_at=:now,body='',last_error='code_unavailable',
                lease_token=NULL,lease_until=NULL
            WHERE finished_at IS NULL AND code IS NOT NULL
              AND EXISTS(SELECT 1 FROM codes c WHERE c.id=n.code
                  AND (c.used_at IS NOT NULL OR c.superseded_at IS NOT NULL OR c.expires_at<=:now))
              AND (lease_until IS NULL OR lease_until<=:now)
            """.trimIndent(),
            args,
        )

        return jdbc.query(
            """
                WITH selected AS (
                SELECT id FROM notifications WHERE finished_at IS NULL AND next_attempt_at<=:now
                  AND (lease_until IS NULL OR lease_until<=:now)
                ORDER BY next_attempt_at,id FOR UPDATE SKIP LOCKED LIMIT :limit
            ), claimed AS (
                UPDATE notifications n SET lease_token=:lease,lease_until=:until,attempts=attempts+1
                FROM selected s WHERE n.id=s.id RETURNING n.*
            )
            SELECT c.*,r.email FROM claimed c JOIN representatives r ON r.id=c.recipient
            """.trimIndent(),
            args,
        ) { row, _ ->
            PendingNotification(
                row.getLong("id"),
                lease,
                row.getString("email"),
                row.getString("subject"),
                row.getString("body"),
                row.getInt("attempts"),
            )
        }
    }

    @Transactional
    override fun sent(
        id: Long,
        lease: UUID,
        now: Instant,
    ) {
        check(
            jdbc.update(
                """
                    UPDATE notifications SET sent_at=:now,finished_at=:now,body='',
                    lease_token=NULL,lease_until=NULL,last_error=NULL
                    WHERE id=:id AND lease_token=:lease AND finished_at IS NULL
                """,
                mapOf("id" to id, "lease" to lease, "now" to now.atOffset(ZoneOffset.UTC)),
            ) == 1,
        ) {
            "Notification lease lost"
        }
    }

    @Transactional
    override fun failed(
        id: Long,
        lease: UUID,
        next: Instant,
        exhausted: Boolean,
    ) {
        check(
            jdbc.update(
                """
                    UPDATE notifications SET next_attempt_at=:next,lease_token=NULL,lease_until=NULL,
                    last_error='delivery_failed',finished_at=CASE WHEN :exhausted THEN :next ELSE NULL END,
                    body=CASE WHEN :exhausted THEN '' ELSE body END
                    WHERE id=:id AND lease_token=:lease AND finished_at IS NULL
                """,
                mapOf(
                    "id" to id,
                    "lease" to lease,
                    "next" to next.atOffset(ZoneOffset.UTC),
                    "exhausted" to exhausted,
                ),
            ) == 1,
        ) {
            "Notification lease lost"
        }
    }
}
