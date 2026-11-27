package dev.grnet.wrpregistration.application.notification

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

class PendingNotification(
    val id: Long,
    val lease: UUID,
    val email: String,
    val subject: String,
    val body: String,
    val attempts: Int,
) {
    override fun toString(): String = "Pending Notification(id=$id)"
}

interface NotificationOutbox {
    /** Claims messages for delivery and leases them until the given instant. */
    fun claim(
        now: Instant,
        lease: UUID,
        until: Instant,
        limit: Int,
    ): List<PendingNotification>

    /** Marks a leased notification as delivered. */
    fun sent(
        id: Long,
        lease: UUID,
        now: Instant,
    )

    /** Records a failed delivery and schedules or closes its retry. */
    fun failed(
        id: Long,
        lease: UUID,
        next: Instant,
        exhausted: Boolean,
    )
}

fun interface NotificationDelivery {
    /** Sends one notification through the configured delivery provider. */
    fun send(
        email: String,
        subject: String,
        body: String,
    )
}

class NotificationDeliveryFailure(
    cause: Throwable,
) : RuntimeException("Mail delivery failed", cause)

class NotificationDeliveryService(
    private val outbox: NotificationOutbox,
    private val delivery: NotificationDelivery,
    private val clock: Clock,
    private val leaseDuration: Duration,
    private val batchSize: Int,
    private val maxAttempts: Int,
    private val id: () -> UUID = UUID::randomUUID,
) {
    init {
        require(!leaseDuration.isNegative && !leaseDuration.isZero)
        require(batchSize in 1..100 && maxAttempts in 1..20)
    }

    /** Claims, delivers, and acknowledges one batch of pending notifications. */
    fun deliverBatch() {
        val now = clock.instant()
        for (item in outbox.claim(now, id(), now.plus(leaseDuration), batchSize)) {
            try {
                delivery.send(item.email, item.subject, item.body)
            } catch (_: NotificationDeliveryFailure) {
                val delay = Duration.ofSeconds(30L * (1L shl item.attempts.coerceAtMost(10)))
                outbox.failed(item.id, item.lease, clock.instant().plus(delay), item.attempts >= maxAttempts)
                continue
            }
            outbox.sent(item.id, item.lease, clock.instant())
        }
    }
}
