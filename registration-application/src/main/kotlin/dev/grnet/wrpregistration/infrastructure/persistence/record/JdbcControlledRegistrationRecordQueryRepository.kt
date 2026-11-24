package dev.grnet.wrpregistration.infrastructure.persistence.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.record.RegistrationCertificate
import dev.grnet.wrpregistration.application.record.RegistrationCertificateFormat
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID

@Repository
class JdbcControlledRegistrationRecordQueryRepository(
    private val jdbcClient: JdbcClient,
) : ControlledRegistrationRecordQueryRepository {
    @Transactional(readOnly = true)
    override fun findAll(query: ControlledRegistrationRecordQuery): ControlledRegistrationRecordPage {
        val total = countRecords(query.organizationInternalId)
        val recordRows = findRecordRows(query)

        if (recordRows.isEmpty()) {
            return ControlledRegistrationRecordPage(
                items = emptyList(),
                total = total,
                limit = query.limit,
                offset = query.offset,
            )
        }

        val certificatesByRecordId =
            findCertificates(
                recordRows.map { row -> row.recordId },
            )

        val items =
            recordRows.map { row ->
                ControlledRegistrationRecord(
                    wrpId = row.wrpId,
                    organizationId = row.organizationId,
                    dataJson = row.dataJson,
                    registrationCertificates =
                        certificatesByRecordId[row.recordId].orEmpty(),
                    publishedAt = row.publishedAt.toInstant(),
                    updatedAt = row.updatedAt.toInstant(),
                )
            }

        return ControlledRegistrationRecordPage(
            items = items,
            total = total,
            limit = query.limit,
            offset = query.offset,
        )
    }

    private fun countRecords(organizationInternalId: UUID): Long =
        jdbcClient
            .sql(
                """
                SELECT COUNT(*)
                FROM registration_records record
                INNER JOIN record_versions version
                    ON version.id = record.current_version
                WHERE record.organization = :organizationInternalId
                  AND record.state = 'published'
                """.trimIndent(),
            ).param(
                "organizationInternalId",
                organizationInternalId,
            ).query(Long::class.javaObjectType)
            .single()

    private fun findRecordRows(query: ControlledRegistrationRecordQuery): List<PersistedControlledRegistrationRecord> =
        jdbcClient
            .sql(
                """
                SELECT
                    record.id AS record_id,
                    record.wrp_id,
                    version.organization_id,
                    version.data::text AS data_json,
                    record.published_at,
                    record.updated_at
                FROM registration_records record
                INNER JOIN record_versions version
                    ON version.id = record.current_version
                WHERE record.organization = :organizationInternalId
                  AND record.state = 'published'
                ORDER BY record.wrp_id ASC, record.id ASC
                LIMIT :limit
                OFFSET :offset
                """.trimIndent(),
            ).param(
                "organizationInternalId",
                query.organizationInternalId,
            ).param("limit", query.limit)
            .param("offset", query.offset)
            .query { resultSet, _ ->
                mapRecordRow(resultSet)
            }.list()

    private fun findCertificates(recordIds: List<UUID>): Map<UUID, List<RegistrationCertificate>> =
        jdbcClient
            .sql(
                """
                SELECT
                    intended_use.record AS record_id,
                    intended_use.intended_use_identifier,
                    certificate.certificate_identifier,
                    certificate.format,
                    certificate.value,
                    certificate.issued_at,
                    certificate.status,
                    certificate.revoked_at
                FROM registration_certificates certificate
                INNER JOIN intended_uses intended_use
                    ON intended_use.id = certificate.intended_use
                WHERE intended_use.record IN (:recordIds)
                ORDER BY
                    intended_use.record ASC,
                    certificate.issued_at ASC,
                    certificate.id ASC
                """.trimIndent(),
            ).param("recordIds", recordIds)
            .query { resultSet, _ ->
                PersistedRegistrationCertificate(
                    recordId =
                        resultSet.getObject(
                            "record_id",
                            UUID::class.java,
                        ),
                    certificate =
                        RegistrationCertificate(
                            intendedUseIdentifier =
                                resultSet.getString(
                                    "intended_use_identifier",
                                ),
                            certificateIdentifier =
                                resultSet.getString(
                                    "certificate_identifier",
                                ),
                            format =
                                RegistrationCertificateFormat.valueOf(
                                    resultSet
                                        .getString("format")
                                        .uppercase(),
                                ),
                            value = resultSet.getString("value"),
                            issuedAt =
                                resultSet
                                    .getObject(
                                        "issued_at",
                                        OffsetDateTime::class.java,
                                    ).toInstant(),
                            status =
                                RegistrationCertificateStatus.valueOf(
                                    resultSet
                                        .getString("status")
                                        .uppercase(),
                                ),
                            revokedAt =
                                resultSet
                                    .getObject(
                                        "revoked_at",
                                        OffsetDateTime::class.java,
                                    )?.toInstant(),
                        ),
                )
            }.list()
            .groupBy(
                keySelector = { persistedCertificate ->
                    persistedCertificate.recordId
                },
                valueTransform = { persistedCertificate ->
                    persistedCertificate.certificate
                },
            )

    private fun mapRecordRow(resultSet: ResultSet): PersistedControlledRegistrationRecord =
        PersistedControlledRegistrationRecord(
            recordId =
                resultSet.getObject(
                    "record_id",
                    UUID::class.java,
                ),
            wrpId = resultSet.getString("wrp_id"),
            organizationId =
                resultSet.getString("organization_id"),
            dataJson = resultSet.getString("data_json"),
            publishedAt =
                resultSet.getObject(
                    "published_at",
                    OffsetDateTime::class.java,
                ),
            updatedAt =
                resultSet.getObject(
                    "updated_at",
                    OffsetDateTime::class.java,
                ),
        )
}

private data class PersistedControlledRegistrationRecord(
    val recordId: UUID,
    val wrpId: String,
    val organizationId: String,
    val dataJson: String,
    val publishedAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
)

private data class PersistedRegistrationCertificate(
    val recordId: UUID,
    val certificate: RegistrationCertificate,
)
