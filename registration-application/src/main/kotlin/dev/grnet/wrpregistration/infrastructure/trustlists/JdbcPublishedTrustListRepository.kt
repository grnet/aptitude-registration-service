package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListOrganization
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRepository
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSnapshot
import dev.grnet.wrpregistration.application.trustlists.ResolvedTrustListEntry
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.sql.Types
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.HexFormat
import java.util.UUID

@Repository
@Transactional(propagation = Propagation.MANDATORY)
class JdbcPublishedTrustListRepository(
    private val jdbc: JdbcClient,
) : PublishedTrustListRepository {
    override fun replace(
        snapshot: PublishedTrustListSnapshot,
        entries: List<ResolvedTrustListEntry>,
    ) {
        val collectedAt = snapshot.collectedAt.truncatedTo(ChronoUnit.MICROS)
        val previousAt =
            jdbc
                .sql("SELECT collected_at FROM published_trust_list_sync WHERE id = 1 FOR UPDATE")
                .query { rs, _ -> rs.getObject(1, OffsetDateTime::class.java)?.toInstant() ?: Instant.MIN }
                .single()
        require(!collectedAt.isBefore(previousAt)) { "Refusing an older trust-list snapshot" }
        val previous =
            jdbc
                .sql(
                    """
                    SELECT m.source_key, m.organization
                    FROM published_trust_list_organizations m
                    JOIN organizations o ON o.id = m.organization
                    ORDER BY o.id FOR UPDATE OF o
                    """.trimIndent(),
                ).query { rs, _ -> rs.getString("source_key") to rs.getObject("organization", UUID::class.java) }
                .list()
                .toMap()
        val at = collectedAt.atOffset(ZoneOffset.UTC)
        val organizations = entries.map { it.organization }.distinctBy { it.sourceKey }
        val current =
            organizations.associate { organization ->
                val id = previous[organization.sourceKey] ?: createOrganization(organization, at)
                jdbc
                    .sql(
                        """
                        UPDATE organizations
                        SET name = :name,
                            legal_name = COALESCE(legal_name, :legalName),
                            street = COALESCE(street, :street),
                            city = COALESCE(city, :city),
                            postal_code = COALESCE(postal_code, :postalCode),
                            country = COALESCE(country, :country),
                            listed = true,
                            updated_at = :at
                        WHERE id = :id
                        """.trimIndent(),
                    ).param("name", organization.name)
                    .param("legalName", organization.legalName, Types.VARCHAR)
                    .param("street", organization.postalAddress?.street, Types.VARCHAR)
                    .param("city", organization.postalAddress?.city, Types.VARCHAR)
                    .param("postalCode", organization.postalAddress?.postalCode, Types.VARCHAR)
                    .param("country", organization.postalAddress?.country, Types.VARCHAR)
                    .param("at", at)
                    .param("id", id)
                    .update()
                jdbc
                    .sql(
                        """
                        INSERT INTO published_trust_list_organizations(source_key, organization, website, last_seen_at)
                        VALUES (:key, :id, :website, :at)
                        ON CONFLICT (source_key) DO UPDATE SET last_seen_at = EXCLUDED.last_seen_at
                        """.trimIndent(),
                    ).param("key", organization.sourceKey)
                    .param("id", id)
                    .param("website", organization.website.toASCIIString())
                    .param("at", at)
                    .update()
                organization.sourceKey to id
            }
        previous.filterKeys { it !in current }.values.forEach { id ->
            jdbc
                .sql("UPDATE organizations SET listed = false, updated_at = :at WHERE id = :id AND listed")
                .param("at", at)
                .param("id", id)
                .update()
        }
        // These are current source-owned records, not Organizations, domains or audit history.
        jdbc.sql("DELETE FROM published_trust_list_entries").update()
        entries.forEach { entry ->
            val fingerprint =
                HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(entry.record.canonicalJson.toByteArray(Charsets.UTF_8)),
                )
            jdbc
                .sql(
                    """
                    INSERT INTO published_trust_list_entries(fingerprint, organization, content, collected_at)
                    VALUES (:fingerprint, :organization, CAST(:content AS jsonb), :at)
                    """.trimIndent(),
                ).param("fingerprint", fingerprint)
                .param("organization", current.getValue(entry.organization.sourceKey))
                .param("content", entry.record.canonicalJson)
                .param("at", at)
                .update()
            entry.record.sources.forEach { source ->
                jdbc
                    .sql(
                        "INSERT INTO published_trust_list_entry_sources(fingerprint, source_uri) VALUES (:fingerprint, :source)",
                    ).param("fingerprint", fingerprint)
                    .param("source", source.toASCIIString())
                    .update()
            }
        }
        jdbc
            .sql("UPDATE published_trust_list_sync SET collected_at = :at WHERE id = 1")
            .param("at", at)
            .update()
    }

    private fun createOrganization(
        organization: PublishedTrustListOrganization,
        at: OffsetDateTime,
    ): UUID =
        jdbc
            .sql(
                """
                INSERT INTO organizations(
                    organization_id, name, legal_name, street, city, postal_code, country,
                    website, listed, created_at, updated_at
                )
                VALUES (
                    :publicId, :name, :legalName, :street, :city, :postalCode, :country,
                    :website, true, :at, :at
                )
                RETURNING id
                """.trimIndent(),
            ).param("publicId", "aptitude-${UUID.nameUUIDFromBytes(organization.sourceKey.toByteArray(Charsets.UTF_8))}")
            .param("name", organization.name)
            .param("legalName", organization.legalName, Types.VARCHAR)
            .param("street", organization.postalAddress?.street, Types.VARCHAR)
            .param("city", organization.postalAddress?.city, Types.VARCHAR)
            .param("postalCode", organization.postalAddress?.postalCode, Types.VARCHAR)
            .param("country", organization.postalAddress?.country, Types.VARCHAR)
            .param("website", organization.website.toASCIIString())
            .param("at", at)
            .query(UUID::class.java)
            .single()
}
