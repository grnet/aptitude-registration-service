package dev.grnet.wrpregistration.infrastructure.persistence.record

import dev.grnet.wrpregistration.application.registration.ApplicationAcceptanceRefused
import dev.grnet.wrpregistration.application.registration.AppliedAcceptance
import dev.grnet.wrpregistration.application.registration.EntityRegisterUpdater
import dev.grnet.wrpregistration.application.registration.RecordChange
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.erdtman.jcs.JsonCanonicalizer
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.ObjectNode
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/**
 * Applies accepted applications to registration_records, record_versions
 * and intended_uses, as described in database.md ("Acceptance").
 *
 * A version holds the submitted data plus the fields that the Entity
 * Register provides: registryURI, and the intendedUseIdentifier, createdAt
 * and revokedAt of the intended uses. Intended uses ended by an edit stay
 * in the data with their revokedAt.
 */
@Repository
class JdbcEntityRegisterUpdater(
    private val jdbcClient: JdbcClient,
    @Value("\${wrp.registry-uri:http://localhost:8080/api/v1}") private val registryUri: String,
) : EntityRegisterUpdater {
    private val jsonMapper = JsonMapper.builder().build()

    @Transactional(propagation = Propagation.MANDATORY)
    override fun apply(
        application: RegistrationApplication,
        acceptedAt: Instant,
        acceptedBy: String,
    ): AppliedAcceptance =
        when (application.intent) {
            ApplicationIntent.CREATE -> publish(application, acceptedAt, acceptedBy)
            ApplicationIntent.EDIT -> edit(application, acceptedAt, acceptedBy)
            ApplicationIntent.REVOKE -> remove(application, acceptedAt)
        }

    private fun publish(
        application: RegistrationApplication,
        acceptedAt: Instant,
        acceptedBy: String,
    ): AppliedAcceptance {
        if (publishedRecordExists(application.wrpId)) {
            throw ApplicationAcceptanceRefused(application.id, "a published record already has OE ID ${application.wrpId}")
        }
        val submitted = submittedData(application)
        val recordId = UUID.randomUUID()
        jdbcClient
            .sql(
                """
                INSERT INTO registration_records (id, wrp_id, organization, state, published_at, updated_at)
                VALUES (:id, :wrpId, :organization, 'published', :at, :at)
                """.trimIndent(),
            ).param("id", recordId)
            .param("wrpId", application.wrpId)
            .param("organization", application.organizationInternalId)
            .param("at", acceptedAt.atOffset(ZoneOffset.UTC))
            .update()

        val uses = IntendedUses(application, existing = emptyMap(), previousData = null, acceptedOn = date(acceptedAt))
        val versionId = insertVersion(recordId, 1, application, submitted, uses.data(submitted), acceptedBy, acceptedAt)
        uses.store(recordId, versionId)
        pointToVersion(recordId, versionId, acceptedAt)
        return AppliedAcceptance(recordId, RecordChange.PUBLISHED)
    }

    private fun edit(
        application: RegistrationApplication,
        acceptedAt: Instant,
        acceptedBy: String,
    ): AppliedAcceptance {
        val record = lockControlledRecord(application)
        val submitted = submittedData(application)
        val previousData =
            jsonMapper.readTree(
                jdbcClient
                    .sql("SELECT data::text FROM record_versions WHERE id = :id")
                    .param("id", record.currentVersion)
                    .query(String::class.java)
                    .single(),
            ) as ObjectNode
        val nextVersion =
            jdbcClient
                .sql("SELECT MAX(version) + 1 FROM record_versions WHERE record = :record")
                .param("record", record.id)
                .query(Int::class.javaObjectType)
                .single()

        val uses = IntendedUses(application, existingUses(record.id), previousData, date(acceptedAt))
        val versionId = insertVersion(record.id, nextVersion, application, submitted, uses.data(submitted), acceptedBy, acceptedAt)
        uses.store(record.id, versionId)
        pointToVersion(record.id, versionId, acceptedAt)
        return AppliedAcceptance(record.id, RecordChange.EDITED)
    }

    private fun remove(
        application: RegistrationApplication,
        acceptedAt: Instant,
    ): AppliedAcceptance {
        val record = lockControlledRecord(application)
        jdbcClient
            .sql(
                """
                UPDATE registration_records
                SET state = 'removed', removed_at = :at, removed_by_application = :application, updated_at = :at
                WHERE id = :id
                """.trimIndent(),
            ).param("at", acceptedAt.atOffset(ZoneOffset.UTC))
            .param("application", application.id)
            .param("id", record.id)
            .update()
        jdbcClient
            .sql("UPDATE intended_uses SET revoked_at = :on WHERE record = :record AND revoked_at IS NULL")
            .param("on", date(acceptedAt))
            .param("record", record.id)
            .update()
        return AppliedAcceptance(record.id, RecordChange.REMOVED)
    }

    /** The submitted data and its reviewed hash (applications.data_sha256). */
    private fun submittedData(application: RegistrationApplication): Submitted =
        jdbcClient
            .sql("SELECT data::text AS data, data_sha256 FROM applications WHERE id = :id")
            .param("id", application.id)
            .query { resultSet, _ ->
                Submitted(
                    data = jsonMapper.readTree(resultSet.getString("data")) as ObjectNode,
                    reviewedSha256 = resultSet.getBytes("data_sha256"),
                )
            }.single()

    private fun publishedRecordExists(wrpId: String): Boolean =
        jdbcClient
            .sql("SELECT EXISTS (SELECT 1 FROM registration_records WHERE wrp_id = :wrpId AND state = 'published')")
            .param("wrpId", wrpId)
            .query(Boolean::class.javaObjectType)
            .single()

    private fun lockControlledRecord(application: RegistrationApplication): LockedRecord {
        val record =
            jdbcClient
                .sql(
                    """
                    SELECT record.id, record.wrp_id, record.organization, record.state::text AS state, record.current_version
                    FROM registration_records record
                    INNER JOIN applications application ON application.target_record = record.id
                    WHERE application.id = :application
                    FOR UPDATE OF record
                    """.trimIndent(),
                ).param("application", application.id)
                .query { resultSet, _ ->
                    LockedRecord(
                        id = resultSet.getObject("id", UUID::class.java),
                        wrpId = resultSet.getString("wrp_id"),
                        organization = resultSet.getObject("organization", UUID::class.java),
                        published = resultSet.getString("state") == "published",
                        currentVersion = resultSet.getObject("current_version", UUID::class.java),
                    )
                }.optional()
                .orElse(null)
        if (record == null || !record.published || record.organization != application.organizationInternalId) {
            throw ApplicationAcceptanceRefused(
                application.id,
                "the record ${application.wrpId} is no longer published by the Organization",
            )
        }
        return record
    }

    private fun existingUses(recordId: UUID): Map<String, ExistingUse> =
        jdbcClient
            .sql(
                """
                SELECT id, intended_use_identifier, created_at, revoked_at, content_sha256
                FROM intended_uses WHERE record = :record
                """.trimIndent(),
            ).param("record", recordId)
            .query { resultSet, _ ->
                ExistingUse(
                    id = resultSet.getObject("id", UUID::class.java),
                    identifier = resultSet.getString("intended_use_identifier"),
                    createdOn = resultSet.getObject("created_at", LocalDate::class.java),
                    ended = resultSet.getObject("revoked_at", LocalDate::class.java) != null,
                    contentSha256 = resultSet.getBytes("content_sha256"),
                )
            }.list()
            .associateBy { it.identifier }

    private fun insertVersion(
        recordId: UUID,
        version: Int,
        application: RegistrationApplication,
        submitted: Submitted,
        data: ObjectNode,
        acceptedBy: String,
        acceptedAt: Instant,
    ): UUID {
        val versionId = UUID.randomUUID()
        val organization =
            jdbcClient
                .sql("SELECT organization_id, name FROM organizations WHERE id = :id")
                .param("id", application.organizationInternalId)
                .query { resultSet, _ ->
                    jsonMapper
                        .createObjectNode()
                        .put("id", resultSet.getString("organization_id"))
                        .put("name", resultSet.getString("name"))
                }.single()
        val withoutIntendedUses = data.deepCopy().also { it.remove(INTENDED_USE) }
        jdbcClient
            .sql(
                """
                INSERT INTO record_versions (
                    id, record, version, application, organization_id, data, data_sha256,
                    reviewed_sha256, organization_snapshot, base_sha256, accepted_by, created_at
                )
                VALUES (
                    :id, :record, :version, :application, :organizationId, CAST(:data AS jsonb), :dataSha256,
                    :reviewedSha256, CAST(:organization AS jsonb), :baseSha256, :acceptedBy, :at
                )
                """.trimIndent(),
            ).param("id", versionId)
            .param("record", recordId)
            .param("version", version)
            .param("application", application.id)
            .param("organizationId", organization.get("id").asString())
            .param("data", data.toString())
            .param("dataSha256", sha256(data))
            .param("reviewedSha256", submitted.reviewedSha256)
            .param("organization", organization.toString())
            .param("baseSha256", sha256(withoutIntendedUses))
            .param("acceptedBy", acceptedBy)
            .param("at", acceptedAt.atOffset(ZoneOffset.UTC))
            .update()
        return versionId
    }

    private fun pointToVersion(
        recordId: UUID,
        versionId: UUID,
        at: Instant,
    ) {
        jdbcClient
            .sql("UPDATE registration_records SET current_version = :version, updated_at = :at WHERE id = :id")
            .param("version", versionId)
            .param("at", at.atOffset(ZoneOffset.UTC))
            .param("id", recordId)
            .update()
    }

    /**
     * The intended uses of a version: the submitted ones, matched by
     * intendedUseIdentifier with those of the record, plus those that
     * ended earlier or end now.
     */
    private inner class IntendedUses(
        private val application: RegistrationApplication,
        private val existing: Map<String, ExistingUse>,
        previousData: ObjectNode?,
        private val acceptedOn: LocalDate,
    ) {
        private val entries = mutableListOf<ObjectNode>()
        private val newUses = mutableListOf<Pair<String, ByteArray>>()
        private val modifiedUses = mutableListOf<Pair<ExistingUse, ByteArray>>()
        private val endedUses = mutableListOf<ExistingUse>()
        private val previousEntries: Map<String, ObjectNode> =
            (previousData?.get(INTENDED_USE) as? ArrayNode)
                ?.mapNotNull { it as? ObjectNode }
                ?.associateBy { it.get(IDENTIFIER).asString() }
                .orEmpty()

        fun data(submitted: Submitted): ObjectNode {
            val data = submitted.data.deepCopy()
            data.put("registryURI", registryUri)
            val submittedUses = (data.get(INTENDED_USE) as? ArrayNode)?.mapNotNull { it as? ObjectNode }.orEmpty()
            val kept = mutableSetOf<String>()
            submittedUses.forEach { use ->
                val content = contentSha256(use)
                val identifier = use.get(IDENTIFIER)?.takeUnless { it.isNull }?.asString()
                if (identifier == null) {
                    val newIdentifier = UUID.randomUUID().toString()
                    use.put(IDENTIFIER, newIdentifier).put(CREATED_AT, acceptedOn.toString())
                    use.remove(REVOKED_AT)
                    newUses += newIdentifier to content
                } else {
                    val current =
                        existing[identifier]?.takeUnless { it.ended }
                            ?: throw ApplicationAcceptanceRefused(
                                application.id,
                                "intended use $identifier is not a valid intended use of the record",
                            )
                    use.put(CREATED_AT, current.createdOn.toString())
                    use.remove(REVOKED_AT)
                    if (!current.contentSha256.contentEquals(content)) modifiedUses += current to content
                    kept += identifier
                }
                entries += use
            }
            existing.values.filter { it.identifier !in kept }.forEach { use ->
                val entry = previousEntries[use.identifier]?.deepCopy() ?: return@forEach
                if (!use.ended) {
                    entry.put(REVOKED_AT, acceptedOn.toString())
                    endedUses += use
                }
                entries += entry
            }
            if (entries.isNotEmpty() || data.has(INTENDED_USE)) {
                data.set(INTENDED_USE, jsonMapper.createArrayNode().addAll(entries))
            }
            return data
        }

        fun store(
            recordId: UUID,
            versionId: UUID,
        ) {
            newUses.forEach { (identifier, content) ->
                jdbcClient
                    .sql(
                        """
                        INSERT INTO intended_uses (
                            record, intended_use_identifier, created_at, first_version, last_modified_version, content_sha256
                        )
                        VALUES (:record, :identifier, :on, :version, :version, :content)
                        """.trimIndent(),
                    ).param("record", recordId)
                    .param("identifier", identifier)
                    .param("on", acceptedOn)
                    .param("version", versionId)
                    .param("content", content)
                    .update()
            }
            modifiedUses.forEach { (use, content) ->
                jdbcClient
                    .sql("UPDATE intended_uses SET last_modified_version = :version, content_sha256 = :content WHERE id = :id")
                    .param("version", versionId)
                    .param("content", content)
                    .param("id", use.id)
                    .update()
            }
            endedUses.forEach { use ->
                jdbcClient
                    .sql("UPDATE intended_uses SET revoked_at = :on WHERE id = :id")
                    .param("on", acceptedOn)
                    .param("id", use.id)
                    .update()
            }
        }
    }

    /** SHA-256 of an intended use without the fields of the Entity Register. */
    private fun contentSha256(use: ObjectNode): ByteArray =
        sha256(use.deepCopy().also { it.remove(listOf(IDENTIFIER, CREATED_AT, REVOKED_AT)) })

    private fun sha256(node: JsonNode): ByteArray =
        MessageDigest
            .getInstance("SHA-256")
            .digest(JsonCanonicalizer(node.toString()).encodedUTF8)

    private fun date(at: Instant): LocalDate = at.atOffset(ZoneOffset.UTC).toLocalDate()

    private class Submitted(
        val data: ObjectNode,
        val reviewedSha256: ByteArray,
    )

    private class LockedRecord(
        val id: UUID,
        val wrpId: String,
        val organization: UUID,
        val published: Boolean,
        val currentVersion: UUID,
    )

    private class ExistingUse(
        val id: UUID,
        val identifier: String,
        val createdOn: LocalDate,
        val ended: Boolean,
        val contentSha256: ByteArray,
    )

    private companion object {
        const val INTENDED_USE = "intendedUse"
        const val IDENTIFIER = "intendedUseIdentifier"
        const val CREATED_AT = "createdAt"
        const val REVOKED_AT = "revokedAt"
    }
}
