package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.application.audit.AuditEvent
import dev.grnet.wrpregistration.application.audit.EventActor
import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.domain.organization.normalizeEmailDomain
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

data class OrganizationAdminView(
    val organizationId: String,
    val name: String,
    val domains: List<String>,
)

interface OrganizationAdminRepository {
    fun listListed(): List<OrganizationAdminView>

    fun lockListed(organizationId: String): UUID?

    /** Returns true only when a new domain ownership row is inserted **/
    fun addDomain(
        organizationId: UUID,
        domain: String,
    ): Boolean
}

@Transactional
class OrganizationAdminService(
    private val repository: OrganizationAdminRepository,
    private val journal: EventJournal,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun list(): List<OrganizationAdminView> = repository.listListed()

    fun addDomain(
        organizationId: String,
        value: String,
        operator: String,
    ): Boolean {
        require(organizationId.isNotBlank()) { " Organization ID is required " }
        val actor = EventActor.Registrar(operator)
        val domain = normalizeEmailDomain(value)
        val organization =
            requireNotNull(repository.lockListed(organizationId)) {
                "Listed Organization not found"
            }
        val added = repository.addDomain(organization, domain)
        if (added) {
            journal.record(
                AuditEvent(
                    action = "organization.domain_added",
                    at = clock.instant(),
                    actor = actor,
                    organizationId = organization,
                    reason = domain,
                ),
            )
        }
        return added
    }
}
