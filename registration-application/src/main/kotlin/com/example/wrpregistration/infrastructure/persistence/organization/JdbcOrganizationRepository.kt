package com.example.wrpregistration.infrastructure.persistence.organization

import com.example.wrpregistration.application.organization.OrganizationRepository
import com.example.wrpregistration.domain.organization.Organization
import java.sql.Types
import java.time.ZoneOffset
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class JdbcOrganizationRepository(
    private val jdbcClient: JdbcClient
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean =
        jdbcClient.sql(
            """
            SELECT EXISTS (
                SELECT 1
                FROM organizations
                WHERE organization_id = :orgId
            )
            """.trimIndent()
        ).param("orgId", orgId).query(Boolean::class.javaObjectType).single()

    override fun save(organization: Organization) {
        val affectedRows = jdbcClient.sql(
            """
            INSERT INTO organizations (
                id,
                organization_id,
                name,
                legal_name,
                street,
                city,
                postal_code,
                country,
                website,
                contact_email,
                created_at,
                updated_at
            )
            VALUES (
                :id,
                :organizationId,
                :name,
                :legalName,
                :street,
                :city,
                :postalCode,
                :country,
                :website,
                :contactEmail,
                :createdAt,
                :updatedAt
            )
            """.trimIndent(),
        )
            .param("id", organization.internalId)
            .param(
                "organizationId",
                organization.organizationId,
            )
            .param("name", organization.name)
            .param(
                "legalName",
                organization.legalName,
                Types.VARCHAR,
            )
            .param(
                "street",
                organization.address?.street,
                Types.VARCHAR,
            )
            .param(
                "city",
                organization.address?.city,
                Types.VARCHAR,
            )
            .param(
                "postalCode",
                organization.address?.postalCode,
                Types.VARCHAR,
            )
            .param(
                "country",
                organization.address?.country,
                Types.VARCHAR,
            )
            .param(
                "website",
                organization.website,
                Types.VARCHAR,
            )
            .param(
                "contactEmail",
                organization.contactEmail,
                Types.VARCHAR,
            )
            .param(
                "createdAt",
                organization.createdAt.atOffset(
                    ZoneOffset.UTC,
                ),
            )
            .param(
                "updatedAt",
                organization.updatedAt.atOffset(
                    ZoneOffset.UTC,
                ),
            )
            .update()

        check(affectedRows == 1) {
            "Expected to insert one Organization, but inserted $affectedRows"
        }
    }
}