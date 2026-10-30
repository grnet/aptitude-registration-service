package com.example.wrpregistration.infrastructure.persistence.registration

import com.example.wrpregistration.application.registration.RegistrationApplicationRepository
import com.example.wrpregistration.domain.registration.ApplicationIntent
import com.example.wrpregistration.domain.registration.ApplicationState
import com.example.wrpregistration.domain.registration.ApplicationStateChange
import com.example.wrpregistration.domain.registration.ApplicationTransitionActor
import com.example.wrpregistration.domain.registration.RegistrationApplication
import com.example.wrpregistration.application.registration.RegistrationApplicationPage
import com.example.wrpregistration.application.registration.RegistrationApplicationQuery
import com.example.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import java.sql.ResultSet
import java.sql.Types
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

@Repository
class JdbcRegistrationApplicationRepository(
    private val jdbcClient: JdbcClient,
) : RegistrationApplicationRepository, RegistrationApplicationQueryRepository {

    override fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication? =
        jdbcClient.sql(
            """
            SELECT
                id,
                organization,
                intent,
                state,
                wrp_id,
                submitted_by,
                submitted_by_name,
                rejection_reason,
                created_at,
                updated_at
            FROM applications
            WHERE id = :applicationId
              AND organization = :organizationInternalId
            """.trimIndent(),
        )
            .param("applicationId", applicationId)
            .param(
                "organizationInternalId",
                organizationInternalId,
            )
            .query { resultSet, _ ->
                mapApplication(resultSet)
            }
            .optional()
            .orElse(null)

    @Transactional(readOnly = true)
    override fun findAll(
        query: RegistrationApplicationQuery,
    ): RegistrationApplicationPage {
        val state = query.state?.name?.lowercase()
        val intent = query.intent?.name?.lowercase()

        val total = jdbcClient.sql(
            """
        SELECT COUNT(*)
        FROM applications
        WHERE organization = :organizationInternalId
          AND (
              CAST(:state AS application_state) IS NULL
              OR state = CAST(:state AS application_state)
          )
          AND (
              CAST(:intent AS application_intent) IS NULL
              OR intent = CAST(:intent AS application_intent)
          )
        """.trimIndent(),
        )
            .param(
                "organizationInternalId",
                query.organizationInternalId,
            )
            .param("state", state, Types.VARCHAR)
            .param("intent", intent, Types.VARCHAR)
            .query(Long::class.javaObjectType)
            .single()

        val items = jdbcClient.sql(
            """
        SELECT
            id,
            organization,
            intent,
            state,
            wrp_id,
            submitted_by,
            submitted_by_name,
            rejection_reason,
            created_at,
            updated_at
        FROM applications
        WHERE organization = :organizationInternalId
          AND (
              CAST(:state AS application_state) IS NULL
              OR state = CAST(:state AS application_state)
          )
          AND (
              CAST(:intent AS application_intent) IS NULL
              OR intent = CAST(:intent AS application_intent)
          )
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        OFFSET :offset
        """.trimIndent(),
        )
            .param(
                "organizationInternalId",
                query.organizationInternalId,
            )
            .param("state", state, Types.VARCHAR)
            .param("intent", intent, Types.VARCHAR)
            .param("limit", query.limit)
            .param("offset", query.offset)
            .query { resultSet, _ ->
                mapApplication(resultSet)
            }
            .list()

        return RegistrationApplicationPage(
            items = items,
            total = total,
            limit = query.limit,
            offset = query.offset,
        )
    }
    @Transactional
    override fun applyStateChange(
        change: ApplicationStateChange,
    ): Boolean {
        val expectedState = requireNotNull(
            change.transition.from,
        ) {
            "A persisted state update must have a previous state"
        }

        val updatedRows = jdbcClient.sql(
            """
            UPDATE applications
            SET
                state = CAST(:newState AS application_state),
                rejection_reason = :rejectionReason,
                updated_at = :updatedAt,
                decided_at = :decidedAt
            WHERE id = :applicationId
              AND organization = :organizationInternalId
              AND state = CAST(:expectedState AS application_state)
            """.trimIndent(),
        )
            .param(
                "newState",
                change.application.state.name.lowercase(),
            )
            .param(
                "rejectionReason",
                change.application.rejectionReason,
                Types.VARCHAR,
            )
            .param(
                "updatedAt",
                change.application.updatedAt.atOffset(
                    ZoneOffset.UTC,
                ),
            )
            .param(
                "decidedAt",
                change.transition.at.atOffset(
                    ZoneOffset.UTC,
                ),
            )
            .param(
                "applicationId",
                change.application.id,
            )
            .param(
                "organizationInternalId",
                change.application.organizationInternalId,
            )
            .param(
                "expectedState",
                expectedState.name.lowercase(),
            )
            .update()

        if (updatedRows == 0) {
            return false
        }

        check(updatedRows == 1) {
            "Expected to update one application, but updated $updatedRows"
        }

        insertTransition(change)

        return true
    }

    private fun insertTransition(
        change: ApplicationStateChange,
    ) {
        val actor = change.transition.actor

        val actorType: String
        val representativeId: UUID?
        val registrarName: String?

        when (actor) {
            is ApplicationTransitionActor.Representative -> {
                actorType = "representative"
                representativeId = actor.internalId
                registrarName = null
            }

            is ApplicationTransitionActor.Registrar -> {
                actorType = "registrar"
                representativeId = null
                registrarName = actor.name
            }
        }

        val insertedRows = jdbcClient.sql(
            """
            INSERT INTO application_transitions (
                application,
                from_state,
                to_state,
                at,
                actor_type,
                actor,
                registrar
            )
            VALUES (
                :applicationId,
                CAST(:fromState AS application_state),
                CAST(:toState AS application_state),
                :transitionAt,
                CAST(:actorType AS actor_type),
                :actor,
                :registrar
            )
            """.trimIndent(),
        )
            .param(
                "applicationId",
                change.application.id,
            )
            .param(
                "fromState",
                change.transition.from
                    ?.name
                    ?.lowercase(),
                Types.VARCHAR,
            )
            .param(
                "toState",
                change.transition.to.name.lowercase(),
            )
            .param(
                "transitionAt",
                change.transition.at.atOffset(
                    ZoneOffset.UTC,
                ),
            )
            .param(
                "actorType",
                actorType,
            )
            .param(
                "actor",
                representativeId,
                Types.OTHER,
            )
            .param(
                "registrar",
                registrarName,
                Types.VARCHAR,
            )
            .update()

        check(insertedRows == 1) {
            "Expected to insert one transition, but inserted $insertedRows"
        }
    }

    private fun mapApplication(
        resultSet: ResultSet,
    ): RegistrationApplication =
        RegistrationApplication(
            id = resultSet.getObject(
                "id",
                UUID::class.java,
            ),
            organizationInternalId = resultSet.getObject(
                "organization",
                UUID::class.java,
            ),
            intent = ApplicationIntent.valueOf(
                resultSet.getString("intent").uppercase(),
            ),
            state = ApplicationState.valueOf(
                resultSet.getString("state").uppercase(),
            ),
            wrpId = resultSet.getString("wrp_id"),
            submittedByInternalId = resultSet.getObject(
                "submitted_by",
                UUID::class.java,
            ),
            submittedByName = resultSet.getString(
                "submitted_by_name",
            ),
            rejectionReason = resultSet.getString(
                "rejection_reason",
            ),
            createdAt = resultSet.getObject(
                "created_at",
                OffsetDateTime::class.java,
            ).toInstant(),
            updatedAt = resultSet.getObject(
                "updated_at",
                OffsetDateTime::class.java,
            ).toInstant(),
        )
}