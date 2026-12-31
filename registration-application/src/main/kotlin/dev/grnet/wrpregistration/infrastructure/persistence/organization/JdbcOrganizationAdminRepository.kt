package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.organization.OrganizationAdminRepository
import dev.grnet.wrpregistration.application.organization.OrganizationAdminView
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class JdbcOrganizationAdminRepository(
    private val jdbc: JdbcClient,
) : OrganizationAdminRepository {
    override fun listListed(): List<OrganizationAdminView> {
        val rows =
            jdbc
                .sql(
                    """
                    SELECT o.organization_id, o.name, d.domain::text AS domain
                    FROM organizations o
                    LEFT JOIN organization_domains d ON d.organization = o.id
                    WHERE o.listed
                    ORDER BY o.organization_id, d.domain
                    """.trimIndent(),
                ).query { rs, _ ->
                    Triple(rs.getString("organization_id"), rs.getString("name"), rs.getString("domain"))
                }.list()
        return rows.groupBy { it.first }.map { (id, entries) ->
            OrganizationAdminView(id, entries.first().second, entries.mapNotNull { it.third })
        }
    }

    override fun lockListed(organizationId: String): UUID? =
        jdbc
            .sql(
                "SELECT id FROM organizations WHERE organization_id = :id AND listed FOR UPDATE",
            ).param("id", organizationId)
            .query(UUID::class.java)
            .optional()
            .orElse(null)

    override fun addDomain(
        organizationId: UUID,
        domain: String,
    ): Boolean {
        val added =
            jdbc
                .sql(
                    """
                    INSERT INTO organization_domains(domain, organization)
                    VALUES (CAST(:domain AS citext), :organization)
                    ON CONFLICT (domain) DO NOTHING
                    """.trimIndent(),
                ).param("domain", domain)
                .param("organization", organizationId)
                .update() == 1
        val owner =
            jdbc
                .sql(
                    "SELECT organization FROM organization_domains WHERE domain = CAST(:domain AS citext)",
                ).param("domain", domain)
                .query(UUID::class.java)
                .single()
        require(owner == organizationId) { "Domain belongs to another Organization" }
        return added
    }
}
