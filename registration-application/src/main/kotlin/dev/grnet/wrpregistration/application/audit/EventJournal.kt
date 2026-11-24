package dev.grnet.wrpregistration.application.audit

import java.time.Instant
import java.util.UUID

sealed interface EventActor {
    data class Member(
        val id: UUID,
    ) : EventActor

    data class Registrar(
        val name: String,
    ) : EventActor {
        init {
            require(name.isNotBlank())
        }
    }

    data object System : EventActor

    data object Anonymous : EventActor
}

data class AuditEvent(
    val action: String,
    val at: Instant,
    val actor: EventActor,
    val organizationId: UUID? = null,
    val representative: UUID? = null,
    val application: UUID? = null,
    val record: UUID? = null,
    val certificate: UUID? = null,
    val reason: String? = null,
) {
    init {
        require(action.matches(Regex("[a-z]+[.][a-z_]+")))
    }
}

class EventNotification(
    val subject: String,
    val body: String,
    val onlyRecipient: UUID? = null,
    val excludeRecipient: UUID? = null,
    val code: UUID? = null,
) {
    override fun toString(): String = "EventNotification([REDACTED])"
}

data class AuditEntry(
    val id: Long,
    val event: AuditEvent,
)

interface EventJournal {
    fun record(
        event: AuditEvent,
        notification: EventNotification? = null,
    ): Long

    fun list(
        organizationId: UUID?,
        beforeId: Long?,
        limit: Int,
    ): List<AuditEntry>
}
