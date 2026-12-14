package dev.grnet.wrpregistration.infrastructure.persistence.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecord
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordPage
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.record.PublicRegisterSearch
import dev.grnet.wrpregistration.application.record.PublishedRecordPage
import dev.grnet.wrpregistration.application.record.PublishedRegistrationRecordQueryRepository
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
) : ControlledRegistrationRecordQueryRepository,
    PublishedRegistrationRecordQueryRepository {
    @Transactional(readOnly = true)
    override fun findPublished(wrpId: String): ControlledRegistrationRecord? {
        val row =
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
                    WHERE record.wrp_id = :wrpId
                      AND record.state = 'published'
                    """.trimIndent(),
                ).param("wrpId", wrpId)
                .query { resultSet, _ ->
                    mapRecordRow(resultSet)
                }.optional()
                .orElse(null)
                ?: return null

        return ControlledRegistrationRecord(
            wrpId = row.wrpId,
            organizationId = row.organizationId,
            dataJson = row.dataJson,
            registrationCertificates =
                findCertificates(listOf(row.recordId))[row.recordId].orEmpty(),
            publishedAt = row.publishedAt.toInstant(),
            updatedAt = row.updatedAt.toInstant(),
        )
    }

    @Transactional(readOnly = true)
    override fun search(search: PublicRegisterSearch): PublishedRecordPage {
        val filters = PublicRegisterFilters()
        filters.jsonPathEquals("$.identifier[*] ? (@.identifier == \$value)", search.identifier)
        filters.jsonPathContains("$.legalPerson.legalName[*]", search.legalName)
        filters.jsonPathContains("$.tradeName", search.tradeName)
        filters.anyOf(
            { it.jsonPathEquals("$.policy[*] ? (@.policyURI == \$value)", search.policy) },
            {
                it.jsonPathEquals(
                    "$CURRENT_INTENDED_USES.privacyPolicy[*] ? (@.policyURI == \$value)",
                    search.policy,
                )
            },
        )
        filters.jsonPathEquals("$.entitlement[*] ? (@ == \$value)", search.entitlement)
        filters.jsonPathEquals(
            "$.usesIntermediary[*].identifier[*] ? (@.identifier == \$value)",
            search.usesIntermediary,
        )
        when (search.isIntermediary) {
            true -> filters.add("version.data @> '{\"isIntermediary\": true}'::jsonb")
            false -> filters.add("NOT (version.data @> '{\"isIntermediary\": true}'::jsonb)")
            null -> Unit
        }
        filters.jsonPathEquals(
            "$CURRENT_INTENDED_USES ? (@.intendedUseIdentifier == \$value)",
            search.intendedUseIdentifier,
        )
        filters.jsonPathEquals(
            "$CURRENT_INTENDED_USES.credential[*] ? (@.format == \$value)",
            search.credentialFormat,
        )
        search.providesAttestation?.let { credential ->
            filters.add(
                "COALESCE(version.data -> 'providesAttestations', '[]'::jsonb) " +
                    "@> jsonb_build_array(CAST(${filters.param(credential)} AS jsonb))",
            )
        }
        filters.anyOf(
            { it.jsonPathContains("$.legalPerson.legalName[*]", search.text) },
            { it.jsonPathContains("$.tradeName", search.text) },
            { it.jsonPathContains("$.srvDescription[*][*].content", search.text) },
            { it.jsonPathContains("$.intendedUse[*].purpose[*].content", search.text) },
        )
        search.organizationId?.let {
            filters.add("version.organization_id = ${filters.param(it)}")
        }
        search.country?.let {
            filters.add("version.data ->> 'country' = ${filters.param(it)}")
        }
        search.afterWrpId?.let {
            filters.add("record.wrp_id > ${filters.param(it)}")
        }

        val rows =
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
                    WHERE record.state = 'published'
                    ${filters.sql()}
                    ORDER BY record.wrp_id ASC
                    LIMIT ${filters.param(search.limit + 1)}
                    """.trimIndent(),
                ).params(filters.params)
                .query { resultSet, _ ->
                    mapRecordRow(resultSet)
                }.list()

        val pageRows = rows.take(search.limit)
        val certificatesByRecordId =
            if (pageRows.isEmpty()) {
                emptyMap()
            } else {
                findCertificates(pageRows.map { row -> row.recordId })
            }

        return PublishedRecordPage(
            items =
                pageRows.map { row ->
                    ControlledRegistrationRecord(
                        wrpId = row.wrpId,
                        organizationId = row.organizationId,
                        dataJson = row.dataJson,
                        registrationCertificates =
                            certificatesByRecordId[row.recordId].orEmpty(),
                        publishedAt = row.publishedAt.toInstant(),
                        updatedAt = row.updatedAt.toInstant(),
                    )
                },
            nextAfterWrpId =
                if (rows.size > search.limit) pageRows.last().wrpId else null,
        )
    }

    /**
     * The WHERE conditions of a search and their named parameters. Values
     * always go into parameters, never into the SQL or the JSON paths.
     */
    private inner class PublicRegisterFilters {
        private val conditions = mutableListOf<String>()
        val params = mutableMapOf<String, Any>()

        fun param(value: Any): String {
            val name = "p${params.size}"
            params[name] = value
            return ":$name"
        }

        fun add(condition: String) {
            conditions += condition
        }

        /** The value is in the path variable `$value`. */
        fun jsonPathEquals(
            path: String,
            value: String?,
        ) {
            if (value == null) return
            add(
                "jsonb_path_exists(version.data, CAST(${param(path)} AS jsonpath), " +
                    "jsonb_build_object('value', CAST(${param(value)} AS text)))",
            )
        }

        /** A string at the path contains the value, ignoring case. */
        fun jsonPathContains(
            path: String,
            value: String?,
        ) {
            if (value == null) return
            add(
                "EXISTS (SELECT 1 FROM jsonb_path_query(version.data, CAST(${param(path)} AS jsonpath)) AS found " +
                    "WHERE jsonb_typeof(found) = 'string' " +
                    "AND found #>> '{}' ILIKE ${param("%${escapeLike(value)}%")} ESCAPE '\\')",
            )
        }

        /** At least one of the conditions added by [alternatives]. */
        fun anyOf(vararg alternatives: (PublicRegisterFilters) -> Unit) {
            val before = conditions.size
            alternatives.forEach { it(this) }
            if (conditions.size - before > 1) {
                val added = conditions.subList(before, conditions.size).toList()
                repeat(added.size) { conditions.removeAt(conditions.size - 1) }
                add(added.joinToString(" OR ", prefix = "(", postfix = ")"))
            }
        }

        fun sql(): String = conditions.joinToString("") { "\nAND $it" }

        private fun escapeLike(value: String): String =
            value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
    }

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

    private companion object {
        /** An intended use that has not ended. */
        const val CURRENT = "(!exists(@.revokedAt) || @.revokedAt == null)"
        const val CURRENT_INTENDED_USES = "\$.intendedUse[*] ? $CURRENT"
    }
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
