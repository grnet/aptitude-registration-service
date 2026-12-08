package dev.grnet.wrpregistration.infrastructure.persistence.registration

import dev.grnet.wrpregistration.application.registration.NewRegistrationApplication
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationPage
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQuery
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationRepository
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationStateChange
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.sql.ResultSet
import java.sql.Types
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JdbcRegistrationApplicationRepository(
    private val jdbcClient: JdbcClient,
) : RegistrationApplicationRepository,
    RegistrationApplicationQueryRepository {
    override fun findByIdForOrganization(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): RegistrationApplication? =
        jdbcClient
            .sql(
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
            ).param("applicationId", applicationId)
            .param(
                "organizationInternalId",
                organizationInternalId,
            ).query { resultSet, _ ->
                mapApplication(resultSet)
            }.optional()
            .orElse(null)

    @Transactional(readOnly = true)
    override fun findAll(query: RegistrationApplicationQuery): RegistrationApplicationPage {
        val state = query.state?.name?.lowercase()
        val intent = query.intent?.name?.lowercase()

        val total =
            jdbcClient
                .sql(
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
                ).param(
                    "organizationInternalId",
                    query.organizationInternalId,
                ).param("state", state, Types.VARCHAR)
                .param("intent", intent, Types.VARCHAR)
                .query(Long::class.javaObjectType)
                .single()

        val items =
            jdbcClient
                .sql(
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
                ).param(
                    "organizationInternalId",
                    query.organizationInternalId,
                ).param("state", state, Types.VARCHAR)
                .param("intent", intent, Types.VARCHAR)
                .param("limit", query.limit)
                .param("offset", query.offset)
                .query { resultSet, _ ->
                    mapApplication(resultSet)
                }.list()

        return RegistrationApplicationPage(
            items = items,
            total = total,
            limit = query.limit,
            offset = query.offset,
        )
    }

    @Transactional(readOnly = true)
    override fun findApplicationHistory(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): List<ApplicationTransition> =
        jdbcClient
            .sql(
                """
                SELECT
                    transition.from_state,
                    transition.to_state,
                    transition.at,
                    transition.actor_type,
                    transition.actor,
                    transition.registrar
                FROM application_transitions transition
                INNER JOIN applications application
                    ON application.id = transition.application
                WHERE transition.application = :applicationId
                  AND application.organization = :organizationInternalId
                ORDER BY transition.at ASC, transition.id ASC
                """.trimIndent(),
            ).param("applicationId", applicationId)
            .param(
                "organizationInternalId",
                organizationInternalId,
            ).query { resultSet, _ ->
                val actor =
                    when (
                        val actorType =
                            resultSet.getString("actor_type")
                    ) {
                        "representative" ->
                            ApplicationTransitionActor.Representative(
                                internalId =
                                    resultSet.getObject(
                                        "actor",
                                        UUID::class.java,
                                    ),
                            )

                        "registrar" ->
                            ApplicationTransitionActor.Registrar(
                                name = resultSet.getString("registrar"),
                            )

                        else ->
                            error(
                                "Unsupported application transition actor " +
                                    "'$actorType'",
                            )
                    }

                ApplicationTransition(
                    from =
                        resultSet
                            .getString("from_state")
                            ?.let { state ->
                                ApplicationState.valueOf(
                                    state.uppercase(),
                                )
                            },
                    to =
                        ApplicationState.valueOf(
                            resultSet.getString("to_state").uppercase(),
                        ),
                    at =
                        resultSet
                            .getObject(
                                "at",
                                OffsetDateTime::class.java,
                            ).toInstant(),
                    actor = actor,
                )
            }.list()

    @Transactional(readOnly = true)
    override fun findApplicationDataJson(
        applicationId: UUID,
        organizationInternalId: UUID,
    ): String? =
        jdbcClient
            .sql(
                """
                SELECT COALESCE(data::text, '') AS data
                FROM applications
                WHERE id = :applicationId
                    AND organization = :organizationInternalId
                """.trimIndent(),
            ).param("applicationId", applicationId)
            .param("organizationInternalId", organizationInternalId)
            .query(String::class.java)
            .optional()
            .orElse(null)
            ?.takeUnless { it.isEmpty() }

    @Transactional
    override fun create(newApplication: NewRegistrationApplication) {
        val change = newApplication.stateChange
        val application = change.application

        val dataSha256 =
            newApplication.canonicalDataJson
                ?.let(::sha256)

        val insertedRows =
            jdbcClient
                .sql(
                    """
                    INSERT INTO applications (
                        id,
                        organization,
                        intent,
                        state,
                        wrp_id,
                        target_record,
                        data,
                        data_sha256,
                        submitted_by,
                        submitted_by_name,
                        rejection_reason,
                        created_at,
                        updated_at,
                        decided_at
                    )
                    VALUES (
                        :applicationId,
                        :organizationInternalId,
                        CAST(:intent AS application_intent),
                        CAST(:state AS application_state),
                        :wrpId,
                        :targetRecordId,
                        CAST(:data AS jsonb),
                        :dataSha256,
                        :submittedBy,
                        :submittedByName,
                        NULL,
                        :createdAt,
                        :updatedAt,
                        NULL
                    )
                    """.trimIndent(),
                ).param("applicationId", application.id)
                .param(
                    "organizationInternalId",
                    application.organizationInternalId,
                ).param("intent", application.intent.name.lowercase())
                .param("state", application.state.name.lowercase())
                .param("wrpId", application.wrpId)
                .param(
                    "targetRecordId",
                    newApplication.targetRecordId,
                    Types.OTHER,
                ).param(
                    "data",
                    newApplication.canonicalDataJson,
                    Types.VARCHAR,
                ).param(
                    "dataSha256",
                    dataSha256,
                    Types.BINARY,
                ).param(
                    "submittedBy",
                    application.submittedByInternalId,
                ).param(
                    "submittedByName",
                    application.submittedByName,
                ).param(
                    "createdAt",
                    application.createdAt.atOffset(ZoneOffset.UTC),
                ).param(
                    "updatedAt",
                    application.updatedAt.atOffset(ZoneOffset.UTC),
                ).update()

        check(insertedRows == 1) {
            "Expected to insert one application, but inserted $insertedRows"
        }

        insertTransition(change)
    }

    override fun findPendingForWrpId(
        organizationInternalId: UUID,
        wrpId: String,
    ): List<RegistrationApplication> =
        jdbcClient
            .sql(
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
                WHERE state = 'pending'
                  AND organization = :organizationInternalId
                  AND wrp_id = :wrpId
                ORDER BY created_at, id
                """.trimIndent(),
            ).param("organizationInternalId", organizationInternalId)
            .param("wrpId", wrpId)
            .query { resultSet, _ -> mapApplication(resultSet) }
            .list()

    @Transactional(readOnly = true)
    override fun findPendingSubmittedBefore(
        submittedBefore: Instant,
        limit: Int,
    ): List<RegistrationApplication> =
        jdbcClient
            .sql(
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
                WHERE state = 'pending'
                  AND created_at <= :submittedBefore
                ORDER BY created_at, id
                LIMIT :limit
                """.trimIndent(),
            ).param("submittedBefore", submittedBefore.atOffset(ZoneOffset.UTC))
            .param("limit", limit)
            .query { resultSet, _ -> mapApplication(resultSet) }
            .list()

    @Transactional
    override fun applyStateChange(change: ApplicationStateChange): Boolean {
        val expectedState =
            requireNotNull(
                change.transition.from,
            ) {
                "A persisted state update must have a previous state"
            }

        val updatedRows =
            jdbcClient
                .sql(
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
                ).param(
                    "newState",
                    change.application.state.name
                        .lowercase(),
                ).param(
                    "rejectionReason",
                    change.application.rejectionReason,
                    Types.VARCHAR,
                ).param(
                    "updatedAt",
                    change.application.updatedAt.atOffset(
                        ZoneOffset.UTC,
                    ),
                ).param(
                    "decidedAt",
                    change.transition.at.atOffset(
                        ZoneOffset.UTC,
                    ),
                ).param(
                    "applicationId",
                    change.application.id,
                ).param(
                    "organizationInternalId",
                    change.application.organizationInternalId,
                ).param(
                    "expectedState",
                    expectedState.name.lowercase(),
                ).update()

        if (updatedRows == 0) {
            return false
        }

        check(updatedRows == 1) {
            "Expected to update one application, but updated $updatedRows"
        }

        insertTransition(change)

        return true
    }

    private fun insertTransition(change: ApplicationStateChange) {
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

        val insertedRows =
            jdbcClient
                .sql(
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
                ).param(
                    "applicationId",
                    change.application.id,
                ).param(
                    "fromState",
                    change.transition.from
                        ?.name
                        ?.lowercase(),
                    Types.VARCHAR,
                ).param(
                    "toState",
                    change.transition.to.name
                        .lowercase(),
                ).param(
                    "transitionAt",
                    change.transition.at.atOffset(
                        ZoneOffset.UTC,
                    ),
                ).param(
                    "actorType",
                    actorType,
                ).param(
                    "actor",
                    representativeId,
                    Types.OTHER,
                ).param(
                    "registrar",
                    registrarName,
                    Types.VARCHAR,
                ).update()

        check(insertedRows == 1) {
            "Expected to insert one transition, but inserted $insertedRows"
        }
    }

    private fun mapApplication(resultSet: ResultSet): RegistrationApplication =
        RegistrationApplication(
            id =
                resultSet.getObject(
                    "id",
                    UUID::class.java,
                ),
            organizationInternalId =
                resultSet.getObject(
                    "organization",
                    UUID::class.java,
                ),
            intent =
                ApplicationIntent.valueOf(
                    resultSet.getString("intent").uppercase(),
                ),
            state =
                ApplicationState.valueOf(
                    resultSet.getString("state").uppercase(),
                ),
            wrpId = resultSet.getString("wrp_id"),
            submittedByInternalId =
                resultSet.getObject(
                    "submitted_by",
                    UUID::class.java,
                ),
            submittedByName =
                resultSet.getString(
                    "submitted_by_name",
                ),
            rejectionReason =
                resultSet.getString(
                    "rejection_reason",
                ),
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
        )

    private fun sha256(value: String): ByteArray =
        MessageDigest
            .getInstance("SHA-256")
            .digest(
                value.toByteArray(StandardCharsets.UTF_8),
            )
}
