package com.example.wrpregistration.infrastructure.persistence.registration

import com.example.wrpregistration.application.registration.PublishedRegistrationRecord
import com.example.wrpregistration.application.registration.PublishedRegistrationRecordRepository
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

@Repository
class JdbcPublishedRegistrationRecordRepository(
    private val jdbcClient: JdbcClient,
) : PublishedRegistrationRecordRepository {

    @Transactional(readOnly = true)
    override fun findByWrpId(
        wrpId: String,
    ): PublishedRegistrationRecord? =
        jdbcClient.sql(
            """
            SELECT
                id,
                wrp_id,
                organization
            FROM registration_records
            WHERE wrp_id = :wrpId
              AND state = 'published'
            """.trimIndent(),
        )
            .param("wrpId", wrpId)
            .query { resultSet, _ ->
                PublishedRegistrationRecord(
                    id = resultSet.getObject(
                        "id",
                        UUID::class.java,
                    ),
                    wrpId = resultSet.getString("wrp_id"),
                    organizationInternalId =
                        resultSet.getObject(
                            "organization",
                            UUID::class.java,
                        ),
                )
            }
            .optional()
            .orElse(null)
}