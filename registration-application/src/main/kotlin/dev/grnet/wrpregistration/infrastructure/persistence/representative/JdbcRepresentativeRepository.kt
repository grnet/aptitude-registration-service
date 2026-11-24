package dev.grnet.wrpregistration.infrastructure.persistence.representative

import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.sql.Types
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JdbcRepresentativeRepository(
    private val jdbcClient: JdbcClient,
) : RepresentativeRepository {
    override fun existsByEmail(email: String): Boolean =
        jdbcClient
            .sql(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM representatives
                    WHERE email = CAST(:email AS citext)
                )
                """.trimIndent(),
            ).param("email", email)
            .query(Boolean::class.javaObjectType)
            .single()

    override fun findByEmail(email: String): Representative? =
        jdbcClient
            .sql(
                """
                SELECT
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at,
                    created_at,
                    updated_at,
                    synced_at
                FROM representatives
                WHERE email = CAST(:email AS citext)
                """.trimIndent(),
            ).param("email", email)
            .query { resultSet, _ -> mapRepresentative(resultSet) }
            .optional()
            .orElse(null)

    override fun findByKeycloakId(keycloakId: UUID): Representative? =
        jdbcClient
            .sql(
                """
                SELECT
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at,
                    created_at,
                    updated_at,
                    synced_at
                FROM representatives
                WHERE keycloak_id = :keycloakId
                """.trimIndent(),
            ).param("keycloakId", keycloakId)
            .query { resultSet, _ ->
                mapRepresentative(resultSet)
            }.optional()
            .orElse(null)

    override fun findRepresentativesByOrganizationId(orgInternalId: UUID): List<Representative> =
        jdbcClient
            .sql(
                """
                SELECT
                    Id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at,
                    created_at,
                    updated_at,
                    synced_at
                FROM representatives
                WHERE organization = :orgInternalId
                ORDER BY joined_at, id
                """.trimIndent(),
            ).param("orgInternalId", orgInternalId)
            .query { resultSet, _ -> mapRepresentative(resultSet) }
            .list()

    @Transactional(propagation = Propagation.MANDATORY)
    override fun findByInternalIdForUpdate(internalId: UUID): Representative? =
        jdbcClient
            .sql(
                """
                SELECT
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at,
                    created_at,
                    updated_at,
                    synced_at
                FROM representatives
                WHERE id = :internalId
                FOR UPDATE
                """.trimIndent(),
            ).param("internalId", internalId)
            .query { resultSet, _ ->
                mapRepresentative(resultSet)
            }.optional()
            .orElse(null)

    override fun save(representative: Representative) {
        val affectedRows =
            jdbcClient
                .sql(
                    """
                    INSERT INTO representatives (
                        id,
                        keycloak_id,
                        email,
                        first_name,
                        last_name,
                        email_verified,
                        active,
                        organization,
                        joined_at,
                        created_at,
                        updated_at,
                        synced_at
                    )
                    VALUES (
                        :id,
                        :keycloakId,
                        :email,
                        :firstName,
                        :lastName,
                        :emailVerified,
                        :active,
                        :organization,
                        :joinedAt,
                        :createdAt,
                        :updatedAt,
                        :syncedAt
                    )
                    ON CONFLICT (id) DO UPDATE SET
                        email = EXCLUDED.email,
                        first_name = EXCLUDED.first_name,
                        last_name = EXCLUDED.last_name,
                        email_verified = EXCLUDED.email_verified,
                        active = EXCLUDED.active,
                        organization = EXCLUDED.organization,
                        joined_at = EXCLUDED.joined_at,
                        updated_at = EXCLUDED.updated_at,
                        synced_at = EXCLUDED.synced_at
                    """.trimIndent(),
                ).param("id", representative.internalID)
                .param("keycloakId", representative.keycloakID)
                .param("email", representative.email)
                .param("firstName", representative.firstName)
                .param("lastName", representative.lastName)
                .param("emailVerified", representative.emailVerified)
                .param("active", representative.active)
                .param(
                    "organization",
                    representative.orgInternalId,
                    Types.OTHER,
                ).param(
                    "joinedAt",
                    representative.joinedAt?.atOffset(ZoneOffset.UTC),
                    Types.TIMESTAMP_WITH_TIMEZONE,
                ).param(
                    "createdAt",
                    representative.createdAt.atOffset(ZoneOffset.UTC),
                ).param(
                    "updatedAt",
                    representative.updatedAt.atOffset(ZoneOffset.UTC),
                ).param(
                    "syncedAt",
                    representative.syncedAt.atOffset(ZoneOffset.UTC),
                ).update()

        check(affectedRows == 1) {
            "Expected to save one Representative, but saved $affectedRows"
        }
    }

    private fun mapRepresentative(resultSet: ResultSet): Representative =
        Representative(
            internalID =
                resultSet.getObject(
                    "id",
                    UUID::class.java,
                ),
            keycloakID =
                resultSet.getObject(
                    "keycloak_id",
                    UUID::class.java,
                ),
            email = resultSet.getString("email"),
            firstName = resultSet.getString("first_name"),
            lastName = resultSet.getString("last_name"),
            emailVerified =
                resultSet.getBoolean(
                    "email_verified",
                ),
            active = resultSet.getBoolean("active"),
            orgInternalId =
                resultSet
                    .getString(
                        "organization",
                    )?.let(UUID::fromString),
            joinedAt =
                resultSet
                    .getObject(
                        "joined_at",
                        OffsetDateTime::class.java,
                    )?.toInstant(),
            createdAt =
                resultSet
                    .getObject(
                        "created_at",
                        OffsetDateTime::class.java,
                    ).toInstant(),
            updatedAt =
                resultSet
                    .getObject(
                        "updated_at",
                        OffsetDateTime::class.java,
                    ).toInstant(),
            syncedAt =
                resultSet
                    .getObject(
                        "synced_at",
                        OffsetDateTime::class.java,
                    ).toInstant(),
        )
}
