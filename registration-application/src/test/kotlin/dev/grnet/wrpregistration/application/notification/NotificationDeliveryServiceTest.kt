package dev.grnet.wrpregistration.application.notification

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationDeliveryServiceTest {
    @Test fun `successful delivery acknowledges the exact lease`() {
        val outbox = FakeOutbox()
        val sent = mutableListOf<String>()
        service(outbox, NotificationDelivery { email, _, _ -> sent += email }).deliverBatch()
        assertEquals(listOf("current@example.test"), sent)
        assertEquals(outbox.token, outbox.acknowledged)
    }

    @Test fun `mail failure schedules a retry without acknowledgement`() {
        val outbox = FakeOutbox()
        service(
            outbox,
            NotificationDelivery { _, _, _ ->
                throw NotificationDeliveryFailure(IllegalStateException("unavailable"))
            },
        ).deliverBatch()
        assertEquals(null, outbox.acknowledged)
        assertEquals(Instant.parse("2026-01-01T00:01:00Z"), outbox.retry)
    }

    private fun service(
        outbox: FakeOutbox,
        delivery: NotificationDelivery,
    ) = NotificationDeliveryService(
        outbox,
        delivery,
        Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
        Duration.ofMinutes(5),
        10,
        8,
    )

    private class FakeOutbox : NotificationOutbox {
        val token = UUID.randomUUID()
        var acknowledged: UUID? = null
        var retry: Instant? = null

        override fun claim(
            now: Instant,
            lease: UUID,
            until: Instant,
            limit: Int,
        ) = listOf(PendingNotification(1, token, "current@example.test", "Subject", "Body", 1))

        override fun sent(
            id: Long,
            lease: UUID,
            now: Instant,
        ) {
            acknowledged = lease
        }

        override fun failed(
            id: Long,
            lease: UUID,
            next: Instant,
            exhausted: Boolean,
        ) {
            retry = next
        }
    }
}
