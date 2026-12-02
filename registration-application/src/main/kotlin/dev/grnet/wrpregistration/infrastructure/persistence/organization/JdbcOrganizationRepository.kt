package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.domain.organization.Organization
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Types
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JdbcOrganizationRepository(
    private val jdbcClient: JdbcClient,
) : OrganizationRepository {
    override fun exists(orgId: String): Boolean =
        jdbcClient
            .sql(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM organizations
                    WHERE organization_id = :orgId
                )
                """.trimIndent(),
            ).param("orgId", orgId)
            .query(Boolean::class.javaObjectType)
            .single()

    override fun findByInternalId(internalId: UUID): Organization? =
        jdbcClient
            .sql(
                """
                SELECT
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
                FROM organizations
                WHERE id = :internalId
                """.trimIndent(),
            ).param(
                "internalId",
                internalId,
            ).query { resultSet, _ ->
                mapOrganization(resultSet)
            }.optional()
            .orElse(null)

    override fun findEmailDomains(internalId: UUID): List<String> =
        jdbcClient
            .sql(
                """
                SELECT domain::text
                FROM organization_domains
                WHERE organization = :internalId
                ORDER BY domain
                """.trimIndent(),
            ).param("internalId", internalId)
            .query { resultSet, _ -> resultSet.getString(1) }
            .list()

    override fun save(organization: Organization) {
        val affectedRows =
            jdbcClient
                .sql(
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
                    ON CONFLICT (id) DO UPDATE SET
                        organization_id = EXCLUDED.organization_id,
                        name = EXCLUDED.name,
                        legal_name = EXCLUDED.legal_name,
                        street = EXCLUDED.street,
                        city = EXCLUDED.city,
                        postal_code = EXCLUDED.postal_code,
                        country = EXCLUDED.country,
                        website = EXCLUDED.website,
                        contact_email = EXCLUDED.contact_email,
                        updated_at = EXCLUDED.updated_at
                    """.trimIndent(),
                ).param("id", organization.internalId)
                .param(
                    "organizationId",
                    organization.organizationId,
                ).param("name", organization.name)
                .param(
                    "legalName",
                    organization.legalName,
                    Types.VARCHAR,
                ).param(
                    "street",
                    organization.address?.street,
                    Types.VARCHAR,
                ).param(
                    "city",
                    organization.address?.city,
                    Types.VARCHAR,
                ).param(
                    "postalCode",
                    organization.address?.postalCode,
                    Types.VARCHAR,
                ).param(
                    "country",
                    organization.address?.country,
                    Types.VARCHAR,
                ).param(
                    "website",
                    organization.website,
                    Types.VARCHAR,
                ).param(
                    "contactEmail",
                    organization.contactEmail,
                    Types.VARCHAR,
                ).param(
                    "createdAt",
                    organization.createdAt.atOffset(
                        ZoneOffset.UTC,
                    ),
                ).param(
                    "updatedAt",
                    organization.updatedAt.atOffset(
                        ZoneOffset.UTC,
                    ),
                ).update()

        check(affectedRows == 1) {
            "Expected to insert one Organization, but inserted $affectedRows"
        }
    }

    private fun mapOrganization(resultSet: ResultSet): Organization =
        Organization(
            internalId =
                resultSet.getObject(
                    "id",
                    UUID::class.java,
                ),
            organizationId = resultSet.getString("organization_id"),
            name = resultSet.getString("name"),
            legalName = resultSet.getString("legal_name"),
            address = mapAddress(resultSet),
            website = resultSet.getString("website"),
            contactEmail = resultSet.getString("contact_email"),
            createdAt = resultSet.getObject("created_at", OffsetDateTime::class.java).toInstant(),
            updatedAt = resultSet.getObject("updated_at", OffsetDateTime::class.java).toInstant(),
        )

    private fun mapAddress(resultSet: ResultSet): PostalAddress? {
        val street = resultSet.getString("street")
        val city = resultSet.getString("city")
        val postalCode = resultSet.getString("postal_code")
        val country = resultSet.getString("country")

        if (
            street == null &&
            city == null &&
            postalCode == null &&
            country == null
        ) {
            return null
        }

        return PostalAddress(
            street = street,
            city = city,
            postalCode = postalCode,
            country = country,
        )
    }
}
