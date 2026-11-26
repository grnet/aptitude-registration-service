package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import dev.grnet.wrpregistration.application.organization.OrganizationListWriter
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Writes listed Organizations and their domains. Writing the same list
 * again changes nothing; a changed name is updated, and a domain listed
 * under another Organization moves to it.
 */
@Repository
class JdbcOrganizationListWriter(
    private val jdbc: JdbcClient,
) : OrganizationListWriter {
    @Transactional
    override fun write(rows: List<OrganizationImportRow>) {
        rows.forEach { row ->
            val organization = upsertOrganization(row)
            row.emailDomains.forEach { domain -> upsertDomain(domain, organization) }
        }
    }

    private fun upsertOrganization(row: OrganizationImportRow): UUID =
        jdbc
            .sql(
                """
                INSERT INTO organizations (organization_id, name, listed)
                VALUES (:organizationId, :name, true)
                ON CONFLICT (organization_id)
                DO UPDATE SET name = EXCLUDED.name, listed = true, updated_at = now()
                RETURNING id
                """.trimIndent(),
            ).param("organizationId", row.id)
            .param("name", row.name)
            .query(UUID::class.java)
            .single()

    private fun upsertDomain(
        domain: String,
        organization: UUID,
    ) {
        jdbc
            .sql(
                """
                INSERT INTO organization_domains (domain, organization)
                VALUES (CAST(:domain AS citext), :organization)
                ON CONFLICT (domain) DO UPDATE SET organization = EXCLUDED.organization
                """.trimIndent(),
            ).param("domain", domain)
            .param("organization", organization)
            .update()
    }
}
