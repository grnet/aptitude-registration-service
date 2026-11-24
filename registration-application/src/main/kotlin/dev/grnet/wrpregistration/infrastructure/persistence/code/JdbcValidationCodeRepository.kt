package dev.grnet.wrpregistration.infrastructure.persistence.code

import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.NewInvitationValidationCode
import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.PendingEmailChange
import dev.grnet.wrpregistration.application.code.PendingValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeKind
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JdbcValidationCodeRepository(
    private val jdbcClient: JdbcClient,
) : ValidationCodeRepository {
    @Transactional(propagation = Propagation.MANDATORY)
    override fun createRegistration(code: NewRegistrationValidationCode) {
        jdbcClient
            .sql(
                """
                UPDATE codes
                SET superseded_at = :createdAt
                WHERE representative = :representativeInternalId
                  AND kind = CAST('registration' AS code_kind)
                  AND used_at IS NULL
                  AND superseded_at IS NULL
                """.trimIndent(),
            ).param(
                "representativeInternalId",
                code.representativeInternalId,
            ).param(
                "createdAt",
                code.createdAt.atOffset(ZoneOffset.UTC),
            ).update()

        val insertedRows =
            jdbcClient
                .sql(
                    """
                    INSERT INTO codes (
                        id,
                        kind,
                        code_hash,
                        representative,
                        created_by_type,
                        created_at,
                        expires_at
                    )
                    VALUES (
                        :id,
                        CAST('registration' AS code_kind),
                        decode(:codeHashHex, 'hex'),
                        :representativeInternalId,
                        CAST('anonymous' AS actor_type),
                        :createdAt,
                        :expiresAt
                    )
                    """.trimIndent(),
                ).param("id", code.id)
                .param("codeHashHex", code.codeHashHex)
                .param(
                    "representativeInternalId",
                    code.representativeInternalId,
                ).param(
                    "createdAt",
                    code.createdAt.atOffset(ZoneOffset.UTC),
                ).param(
                    "expiresAt",
                    code.expiresAt.atOffset(ZoneOffset.UTC),
                ).update()

        check(insertedRows == 1) {
            "Expected to create one registration code, but created $insertedRows"
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun replaceEmailChange(code: NewEmailChangeValidationCode) {
        jdbcClient
            .sql(
                """
                UPDATE codes
                SET superseded_at = :createdAt
                WHERE representative = :representativeInternalId
                  AND kind = CAST('email_change' AS code_kind)
                  AND used_at IS NULL
                  AND superseded_at IS NULL
                """.trimIndent(),
            ).param(
                "representativeInternalId",
                code.representativeInternalId,
            ).param(
                "createdAt",
                code.createdAt.atOffset(ZoneOffset.UTC),
            ).update()

        val insertedRows =
            jdbcClient
                .sql(
                    """
                    INSERT INTO codes (
                        id,
                        kind,
                        code_hash,
                        representative,
                        new_email,
                        created_by_type,
                        created_by,
                        created_at,
                        expires_at
                    )
                    VALUES (
                        :id,
                        CAST('email_change' AS code_kind),
                        decode(:codeHashHex, 'hex'),
                        :representativeInternalId,
                        :newEmail,
                        CAST('representative' AS actor_type),
                        :representativeInternalId,
                        :createdAt,
                        :expiresAt
                    )
                    """.trimIndent(),
                ).param("id", code.id)
                .param("codeHashHex", code.codeHashHex)
                .param(
                    "representativeInternalId",
                    code.representativeInternalId,
                ).param("newEmail", code.newEmail)
                .param(
                    "createdAt",
                    code.createdAt.atOffset(ZoneOffset.UTC),
                ).param(
                    "expiresAt",
                    code.expiresAt.atOffset(ZoneOffset.UTC),
                ).update()

        check(insertedRows == 1) {
            "Expected to create one email-change code, but created $insertedRows"
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun createInvitation(code: NewInvitationValidationCode) {
        val insertedRows =
            jdbcClient
                .sql(
                    """
                    INSERT INTO codes (
                        id,
                        kind,
                        code_hash,
                        representative,
                        organization,
                        created_by_type,
                        created_by,
                        created_at,
                        expires_at
                    )
                    VALUES (
                        :id,
                        CAST('invitation' AS code_kind),
                        decode(:codeHashHex, 'hex'),
                        :representativeInternalId,
                        :organizationInternalId,
                        CAST('representative' AS actor_type),
                        :createdByRepresentativeInternalId,
                        :createdAt,
                        :expiresAt
                    )
                    """.trimIndent(),
                ).param("id", code.id)
                .param("codeHashHex", code.codeHashHex)
                .param(
                    "representativeInternalId",
                    code.representativeInternalId,
                ).param(
                    "organizationInternalId",
                    code.organizationInternalId,
                ).param(
                    "createdByRepresentativeInternalId",
                    code.invitedByRepresentativeInternalId,
                ).param("createdAt", code.createdAt.atOffset(ZoneOffset.UTC))
                .param("expiresAt", code.expiresAt.atOffset(ZoneOffset.UTC))
                .update()

        check(insertedRows == 1) {
            "Expected to create one invitation code, but created $insertedRows"
        }
    }

    override fun findPendingEmailChange(
        representativeInternalId: UUID,
        queriedAt: java.time.Instant,
    ): PendingEmailChange? =
        jdbcClient
            .sql(
                """
                SELECT new_email
                FROM codes
                WHERE kind = CAST('email_change' AS code_kind)
                  AND representative = :representativeInternalId
                  AND used_at IS NULL
                  AND superseded_at IS NULL
                  AND expires_at > :queriedAt
                ORDER BY created_at DESC
                LIMIT 1
                """.trimIndent(),
            ).param(
                "representativeInternalId",
                representativeInternalId,
            ).param(
                "queriedAt",
                queriedAt.atOffset(ZoneOffset.UTC),
            ).query { resultSet, _ ->
                PendingEmailChange(
                    email =
                        checkNotNull(
                            resultSet.getString("new_email"),
                        ) {
                            "Pending email-change code has no new email"
                        },
                )
            }.optional()
            .orElse(null)

    @Transactional(propagation = Propagation.MANDATORY)
    override fun findValidForUpdate(
        codeHashHex: String,
        validatedAt: java.time.Instant,
    ): PendingValidationCode? =
        jdbcClient
            .sql(
                """
                SELECT
                    id,
                    kind,
                    representative,
                    new_email,
                    organization,
                    created_at,
                    expires_at
                FROM codes
                WHERE code_hash = decode(:codeHashHex, 'hex')
                  AND used_at IS NULL
                  AND superseded_at IS NULL
                  AND expires_at > :validatedAt
                FOR UPDATE
                """.trimIndent(),
            ).param("codeHashHex", codeHashHex)
            .param(
                "validatedAt",
                validatedAt.atOffset(ZoneOffset.UTC),
            ).query { resultSet, _ ->
                mapCode(resultSet)
            }.optional()
            .orElse(null)

    @Transactional(propagation = Propagation.MANDATORY)
    override fun markUsed(
        codeId: UUID,
        usedAt: java.time.Instant,
    ): Boolean {
        val updatedRows =
            jdbcClient
                .sql(
                    """
                    UPDATE codes
                    SET used_at = :usedAt
                    WHERE id = :codeId
                      AND used_at IS NULL
                      AND superseded_at IS NULL
                      AND expires_at > :usedAt
                    """.trimIndent(),
                ).param("codeId", codeId)
                .param(
                    "usedAt",
                    usedAt.atOffset(ZoneOffset.UTC),
                ).update()

        return updatedRows == 1
    }

    private fun mapCode(resultSet: ResultSet): PendingValidationCode =
        PendingValidationCode(
            id = resultSet.getObject("id", UUID::class.java),
            kind =
                ValidationCodeKind.valueOf(
                    resultSet.getString("kind").uppercase(),
                ),
            representativeInternalId =
                resultSet.getObject(
                    "representative",
                    UUID::class.java,
                ),
            newEmail = resultSet.getString("new_email"),
            organizationInternalId =
                resultSet.getObject(
                    "organization",
                    UUID::class.java,
                ),
            createdAt =
                resultSet
                    .getObject(
                        "created_at",
                        OffsetDateTime::class.java,
                    ).toInstant(),
            expiresAt =
                resultSet
                    .getObject(
                        "expires_at",
                        OffsetDateTime::class.java,
                    ).toInstant(),
        )
}
