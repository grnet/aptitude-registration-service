package dev.grnet.wrpregistration.infrastructure.persistence.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.PublicRegisterSearch
import dev.grnet.wrpregistration.application.record.RegistrationCertificateStatus
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcControlledRegistrationRecordQueryRepositoryTest
    @Autowired
    constructor(
        private val repository: JdbcControlledRegistrationRecordQueryRepository,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        private val jsonMapper = JsonMapper.builder().build()

        @BeforeEach
        fun cleanDatabase() {
            jdbcTemplate.execute(
                """
                TRUNCATE TABLE
                    registration_certificates,
                    intended_uses,
                    record_versions,
                    registration_records,
                    application_transitions,
                    applications,
                    representatives,
                    organizations
                RESTART IDENTITY CASCADE
                """.trimIndent(),
            )
        }

        @Test
        fun `findAll returns current data and certificate history only for organization`() {
            val organization =
                insertOrganization(
                    businessId = "org-acme",
                    email = "acme@example.com",
                )
            val record =
                insertRecord(
                    organization = organization,
                    wrpId = "wrp-acme",
                    dataJson =
                        "{\"identifier\":[],\"versionMarker\":\"one\"}",
                )
            val currentVersionId =
                insertNextVersion(
                    organization = organization,
                    record = record,
                    dataJson =
                        "{\"identifier\":[],\"versionMarker\":\"two\"}",
                )
            insertCertificateHistory(
                recordId = record.recordId,
                versionId = currentVersionId,
            )

            val otherOrganization =
                insertOrganization(
                    businessId = "org-other",
                    email = "other@example.com",
                )
            insertRecord(
                organization = otherOrganization,
                wrpId = "wrp-other",
                dataJson =
                    "{\"identifier\":[],\"versionMarker\":\"other\"}",
            )

            val page =
                repository.findAll(
                    ControlledRegistrationRecordQuery(
                        organizationInternalId = organization.organizationId,
                    ),
                )

            assertEquals(1L, page.total)
            assertEquals(50, page.limit)
            assertEquals(0, page.offset)
            assertEquals(1, page.items.size)

            val result = page.items.single()
            assertEquals("wrp-acme", result.wrpId)
            assertEquals("org-acme", result.organizationId)
            assertEquals(
                "two",
                jsonMapper
                    .readTree(result.dataJson)
                    .get("versionMarker")
                    .asString(),
            )
            assertEquals(
                listOf(
                    RegistrationCertificateStatus.VALID,
                    RegistrationCertificateStatus.REVOKED,
                ),
                result.registrationCertificates.map { it.status },
            )
            assertEquals(
                listOf("certificate-valid", "certificate-revoked"),
                result.registrationCertificates.map {
                    it.certificateIdentifier
                },
            )
        }

        @Test
        fun `findAll orders and paginates records before loading certificates`() {
            val organization =
                insertOrganization(
                    businessId = "org-acme",
                    email = "acme@example.com",
                )
            insertRecord(
                organization = organization,
                wrpId = "wrp-charlie",
                dataJson = "{\"identifier\":[]}",
            )
            insertRecord(
                organization = organization,
                wrpId = "wrp-alpha",
                dataJson = "{\"identifier\":[]}",
            )
            insertRecord(
                organization = organization,
                wrpId = "wrp-bravo",
                dataJson = "{\"identifier\":[]}",
            )

            val page =
                repository.findAll(
                    ControlledRegistrationRecordQuery(
                        organizationInternalId = organization.organizationId,
                        limit = 1,
                        offset = 1,
                    ),
                )

            assertEquals(3L, page.total)
            assertEquals(1, page.limit)
            assertEquals(1, page.offset)
            assertEquals(listOf("wrp-bravo"), page.items.map { it.wrpId })
            assertTrue(
                page.items
                    .single()
                    .registrationCertificates
                    .isEmpty(),
            )
        }

        @Test
        fun `findAll returns empty page for organization without records`() {
            val page =
                repository.findAll(
                    ControlledRegistrationRecordQuery(
                        organizationInternalId = UUID.randomUUID(),
                        limit = 20,
                        offset = 5,
                    ),
                )

            assertEquals(0L, page.total)
            assertEquals(20, page.limit)
            assertEquals(5, page.offset)
            assertTrue(page.items.isEmpty())
        }

        @Test
        fun `findPublished returns the current data and certificates of a WRP`() {
            val organization =
                insertOrganization(
                    businessId = "org-acme",
                    email = "acme@example.com",
                )
            val record =
                insertRecord(
                    organization = organization,
                    wrpId = "wrp-acme",
                    dataJson =
                        "{\"identifier\":[],\"versionMarker\":\"one\"}",
                )
            val currentVersionId =
                insertNextVersion(
                    organization = organization,
                    record = record,
                    dataJson =
                        "{\"identifier\":[],\"versionMarker\":\"two\"}",
                )
            insertCertificateHistory(
                recordId = record.recordId,
                versionId = currentVersionId,
            )
            insertRecord(
                organization = organization,
                wrpId = "wrp-other",
                dataJson = "{\"identifier\":[]}",
            )

            val result = assertNotNull(repository.findPublished("wrp-acme"))

            assertEquals("wrp-acme", result.wrpId)
            assertEquals("org-acme", result.organizationId)
            assertEquals(
                "two",
                jsonMapper
                    .readTree(result.dataJson)
                    .get("versionMarker")
                    .asString(),
            )
            assertEquals(
                listOf("certificate-valid", "certificate-revoked"),
                result.registrationCertificates.map {
                    it.certificateIdentifier
                },
            )
        }

        @Test
        fun `findPublished does not return removed or unknown WRPs`() {
            val organization =
                insertOrganization(
                    businessId = "org-acme",
                    email = "acme@example.com",
                )
            val record =
                insertRecord(
                    organization = organization,
                    wrpId = "wrp-removed",
                    dataJson = "{\"identifier\":[]}",
                )
            jdbcTemplate.update(
                """
                UPDATE registration_records
                SET state = 'removed',
                    removed_at = now(),
                    removed_by_registrar = 'Registry Officer'
                WHERE id = ?
                """.trimIndent(),
                record.recordId,
            )

            assertNull(repository.findPublished("wrp-removed"))
            assertNull(repository.findPublished("wrp-unknown"))
        }

        @Test
        fun `search lists the published WRPs by WRP ID, one page at a time`() {
            insertSearchRecords()

            assertEquals(listOf("wrp-alpha", "wrp-bravo", "wrp-charlie"), searchWrpIds(PublicRegisterSearch()))

            val first = repository.search(PublicRegisterSearch(limit = 2))
            assertEquals(listOf("wrp-alpha", "wrp-bravo"), first.items.map { it.wrpId })
            assertEquals("wrp-bravo", first.nextAfterWrpId)

            val second = repository.search(PublicRegisterSearch(afterWrpId = "wrp-bravo", limit = 2))
            assertEquals(listOf("wrp-charlie"), second.items.map { it.wrpId })
            assertNull(second.nextAfterWrpId)
        }

        @Test
        fun `search filters by the data of the WRPs`() {
            insertSearchRecords()

            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(identifier = "wrp-alpha")))
            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(legalName = "alpha bank")))
            assertEquals(listOf("wrp-charlie"), searchWrpIds(PublicRegisterSearch(legalName = "100%")))
            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(tradeName = "PAY")))
            assertEquals(
                listOf("wrp-alpha"),
                searchWrpIds(PublicRegisterSearch(policy = "https://alpha.example/privacy")),
            )
            assertEquals(
                listOf("wrp-alpha"),
                searchWrpIds(PublicRegisterSearch(policy = "https://alpha.example/iu-privacy")),
            )
            assertEquals(listOf("wrp-bravo"), searchWrpIds(PublicRegisterSearch(entitlement = PID_PROVIDER)))
            assertEquals(listOf("wrp-charlie"), searchWrpIds(PublicRegisterSearch(usesIntermediary = "wrp-bravo")))
            assertEquals(listOf("wrp-bravo"), searchWrpIds(PublicRegisterSearch(isIntermediary = true)))
            assertEquals(
                listOf("wrp-alpha", "wrp-charlie"),
                searchWrpIds(PublicRegisterSearch(isIntermediary = false)),
            )
            assertEquals(
                listOf("wrp-alpha"),
                searchWrpIds(
                    PublicRegisterSearch(
                        providesAttestation = "{\"meta\":{\"vct_values\":[\"https://alpha.example/bank-account\"]}}",
                    ),
                ),
            )
            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(text = "banking")))
            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(text = "open an ACCOUNT")))
            assertEquals(listOf("wrp-charlie"), searchWrpIds(PublicRegisterSearch(organizationId = "org-other")))
            assertEquals(listOf("wrp-alpha", "wrp-charlie"), searchWrpIds(PublicRegisterSearch(country = "EL")))
            assertEquals(emptyList(), searchWrpIds(PublicRegisterSearch(country = "DE", text = "alpha")))
        }

        @Test
        fun `search looks only at current intended uses`() {
            insertSearchRecords()

            assertEquals(
                listOf("wrp-alpha"),
                searchWrpIds(PublicRegisterSearch(intendedUseIdentifier = "iu-alpha-1")),
            )
            assertEquals(
                emptyList(),
                searchWrpIds(PublicRegisterSearch(intendedUseIdentifier = "iu-alpha-ended")),
            )
            assertEquals(listOf("wrp-alpha"), searchWrpIds(PublicRegisterSearch(credentialFormat = "dc+sd-jwt")))
            assertEquals(emptyList(), searchWrpIds(PublicRegisterSearch(credentialFormat = "mso_mdoc")))
        }

        private fun searchWrpIds(search: PublicRegisterSearch): List<String> = repository.search(search).items.map { it.wrpId }

        /** Three published WRPs and a removed one (wrp-delta). */
        private fun insertSearchRecords() {
            val organization = insertOrganization(businessId = "org-acme", email = "acme@example.com")
            val other = insertOrganization(businessId = "org-other", email = "other@example.com")
            insertRecord(
                organization = organization,
                wrpId = "wrp-alpha",
                dataJson =
                    """
                    {
                      "identifier": [{"identifier": "wrp-alpha", "type": "http://data.europa.eu/eudi/id/VATIN"}],
                      "legalPerson": {"legalName": ["Alpha Bank S.A."]},
                      "tradeName": "AlphaPay",
                      "country": "EL",
                      "entitlement": ["$SERVICE_PROVIDER"],
                      "isIntermediary": false,
                      "policy": [{"type": "privacy-policy", "policyURI": "https://alpha.example/privacy"}],
                      "srvDescription": [[{"lang": "en", "content": "Online banking"}]],
                      "providesAttestations": [{
                        "format": "dc+sd-jwt",
                        "meta": {"vct_values": ["https://alpha.example/bank-account"]},
                        "claim": [{"path": ["iban"]}]
                      }],
                      "intendedUse": [
                        {
                          "intendedUseIdentifier": "iu-alpha-1",
                          "purpose": [{"lang": "en", "content": "Open an account"}],
                          "privacyPolicy": [{"type": "privacy-policy", "policyURI": "https://alpha.example/iu-privacy"}],
                          "credential": [{"format": "dc+sd-jwt", "meta": {"vct_values": ["https://example.eu/pid"]}}],
                          "createdAt": "2026-12-01"
                        },
                        {
                          "intendedUseIdentifier": "iu-alpha-ended",
                          "purpose": [{"lang": "en", "content": "Old use"}],
                          "privacyPolicy": [],
                          "credential": [{"format": "mso_mdoc", "meta": {}}],
                          "createdAt": "2026-10-01",
                          "revokedAt": "2026-11-01"
                        }
                      ]
                    }
                    """.trimIndent(),
            )
            insertRecord(
                organization = organization,
                wrpId = "wrp-bravo",
                dataJson =
                    """
                    {
                      "identifier": [{"identifier": "wrp-bravo"}],
                      "legalPerson": {"legalName": ["Bravo Health"]},
                      "country": "DE",
                      "entitlement": ["$PID_PROVIDER"],
                      "isIntermediary": true
                    }
                    """.trimIndent(),
            )
            insertRecord(
                organization = other,
                wrpId = "wrp-charlie",
                dataJson =
                    """
                    {
                      "identifier": [{"identifier": "wrp-charlie"}],
                      "legalPerson": {"legalName": ["Charlie 100% Ltd"]},
                      "country": "EL",
                      "usesIntermediary": [{"identifier": [{"identifier": "wrp-bravo"}], "tradeName": "Bravo"}]
                    }
                    """.trimIndent(),
            )
            val removed =
                insertRecord(
                    organization = organization,
                    wrpId = "wrp-delta",
                    dataJson =
                        """
                        {
                          "identifier": [{"identifier": "wrp-delta"}],
                          "country": "EL",
                          "intendedUse": [{"intendedUseIdentifier": "iu-delta", "createdAt": "2026-12-01"}]
                        }
                        """.trimIndent(),
                )
            jdbcTemplate.update(
                """
                UPDATE registration_records
                SET state = 'removed',
                    removed_at = now(),
                    removed_by_registrar = 'Registry Officer'
                WHERE id = ?
                """.trimIndent(),
                removed.recordId,
            )
        }

        private fun insertOrganization(
            businessId: String,
            email: String,
        ): OrganizationFixture {
            val organizationId = UUID.randomUUID()
            val representativeId = UUID.randomUUID()

            jdbcTemplate.update(
                """
                INSERT INTO organizations (id, organization_id, name)
                VALUES (?, ?, ?)
                """.trimIndent(),
                organizationId,
                businessId,
                "Organization $businessId",
            )
            jdbcTemplate.update(
                """
                INSERT INTO representatives (
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    organization,
                    joined_at
                )
                VALUES (?, ?, ?, 'Maria', 'Example', ?, now())
                """.trimIndent(),
                representativeId,
                UUID.randomUUID(),
                email,
                organizationId,
            )

            return OrganizationFixture(
                organizationId = organizationId,
                representativeId = representativeId,
                businessId = businessId,
            )
        }

        private fun insertRecord(
            organization: OrganizationFixture,
            wrpId: String,
            dataJson: String,
        ): RecordFixture {
            val recordId = UUID.randomUUID()
            val applicationId =
                insertAcceptedApplication(
                    organization = organization,
                    wrpId = wrpId,
                    intent = "create",
                    targetRecordId = null,
                    dataJson = dataJson,
                )
            val versionId = UUID.randomUUID()
            val publishedAt = Instant.parse("2026-10-30T10:00:00Z")

            jdbcTemplate.update(
                """
                INSERT INTO registration_records (
                    id,
                    wrp_id,
                    organization,
                    published_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
                recordId,
                wrpId,
                organization.organizationId,
                publishedAt.atOffset(ZoneOffset.UTC),
                publishedAt.atOffset(ZoneOffset.UTC),
            )
            insertVersion(
                versionId = versionId,
                recordId = recordId,
                applicationId = applicationId,
                version = 1,
                organizationBusinessId = organization.businessId,
                dataJson = dataJson,
            )
            updateCurrentVersion(recordId, versionId, publishedAt)

            return RecordFixture(
                recordId = recordId,
                wrpId = wrpId,
                currentVersionId = versionId,
            )
        }

        private fun insertNextVersion(
            organization: OrganizationFixture,
            record: RecordFixture,
            dataJson: String,
        ): UUID {
            val applicationId =
                insertAcceptedApplication(
                    organization = organization,
                    wrpId = record.wrpId,
                    intent = "edit",
                    targetRecordId = record.recordId,
                    dataJson = dataJson,
                )
            val versionId = UUID.randomUUID()
            insertVersion(
                versionId = versionId,
                recordId = record.recordId,
                applicationId = applicationId,
                version = 2,
                organizationBusinessId = organization.businessId,
                dataJson = dataJson,
            )
            updateCurrentVersion(
                recordId = record.recordId,
                versionId = versionId,
                updatedAt = Instant.parse("2026-10-31T10:00:00Z"),
            )
            return versionId
        }

        private fun insertAcceptedApplication(
            organization: OrganizationFixture,
            wrpId: String,
            intent: String,
            targetRecordId: UUID?,
            dataJson: String,
        ): UUID {
            val applicationId = UUID.randomUUID()
            jdbcTemplate.update(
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
                    decided_at
                )
                VALUES (
                    ?,
                    ?,
                    CAST(? AS application_intent),
                    CAST('accepted' AS application_state),
                    ?,
                    ?,
                    CAST(? AS jsonb),
                    decode('00', 'hex'),
                    ?,
                    'Maria Example',
                    now()
                )
                """.trimIndent(),
                applicationId,
                organization.organizationId,
                intent,
                wrpId,
                targetRecordId,
                dataJson,
                organization.representativeId,
            )
            return applicationId
        }

        private fun insertVersion(
            versionId: UUID,
            recordId: UUID,
            applicationId: UUID,
            version: Int,
            organizationBusinessId: String,
            dataJson: String,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO record_versions (
                    id,
                    record,
                    version,
                    application,
                    organization_id,
                    data,
                    data_sha256,
                    reviewed_sha256,
                    organization_snapshot,
                    base_sha256,
                    accepted_by
                )
                VALUES (
                    ?, ?, ?, ?, ?, CAST(? AS jsonb),
                    decode('00', 'hex'),
                    decode('00', 'hex'),
                    CAST('{"name":"Organization"}' AS jsonb),
                    decode('00', 'hex'),
                    'Registry Officer'
                )
                """.trimIndent(),
                versionId,
                recordId,
                version,
                applicationId,
                organizationBusinessId,
                dataJson,
            )
        }

        private fun updateCurrentVersion(
            recordId: UUID,
            versionId: UUID,
            updatedAt: Instant,
        ) {
            jdbcTemplate.update(
                """
                UPDATE registration_records
                SET current_version = ?, updated_at = ?
                WHERE id = ?
                """.trimIndent(),
                versionId,
                updatedAt.atOffset(ZoneOffset.UTC),
                recordId,
            )
        }

        private fun insertCertificateHistory(
            recordId: UUID,
            versionId: UUID,
        ) {
            val intendedUseId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO intended_uses (
                    id,
                    record,
                    intended_use_identifier,
                    created_at,
                    first_version,
                    last_modified_version,
                    content_sha256
                )
                VALUES (
                    ?, ?, 'use-payment', DATE '2026-10-30',
                    ?, ?, decode('00', 'hex')
                )
                """.trimIndent(),
                intendedUseId,
                recordId,
                versionId,
                versionId,
            )
            insertCertificate(
                intendedUseId = intendedUseId,
                identifier = "certificate-valid",
                hashHex = "01",
                issuedAt = "2026-10-30T11:00:00Z",
                status = "valid",
                revokedAt = null,
            )
            insertCertificate(
                intendedUseId = intendedUseId,
                identifier = "certificate-revoked",
                hashHex = "02",
                issuedAt = "2026-10-30T12:00:00Z",
                status = "revoked",
                revokedAt = "2026-10-31T12:00:00Z",
            )
        }

        private fun insertCertificate(
            intendedUseId: UUID,
            identifier: String,
            hashHex: String,
            issuedAt: String,
            status: String,
            revokedAt: String?,
        ) {
            val revoked = status == "revoked"
            jdbcTemplate.update(
                """
                INSERT INTO registration_certificates (
                    id,
                    intended_use,
                    certificate_identifier,
                    format,
                    value,
                    value_sha256,
                    issued_at,
                    status,
                    revoked_at,
                    recorded_by,
                    revocation_recorded_at,
                    revocation_recorded_by
                )
                VALUES (
                    ?, ?, ?, CAST('jwt' AS certificate_format), ?,
                    decode(?, 'hex'), ?, CAST(? AS certificate_status),
                    ?, 'Registry Officer', ?, ?
                )
                """.trimIndent(),
                UUID.randomUUID(),
                intendedUseId,
                identifier,
                "header.payload.signature-$identifier",
                hashHex,
                OffsetDateTime.parse(issuedAt),
                status,
                revokedAt?.let(OffsetDateTime::parse),
                if (revoked) OffsetDateTime.parse(revokedAt) else null,
                if (revoked) "Registry Officer" else null,
            )
        }

        private data class OrganizationFixture(
            val organizationId: UUID,
            val representativeId: UUID,
            val businessId: String,
        )

        private data class RecordFixture(
            val recordId: UUID,
            val wrpId: String,
            val currentVersionId: UUID,
        )

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres =
                PostgreSQLContainer("postgres:18.6-alpine")

            private const val SERVICE_PROVIDER = "https://uri.etsi.org/19475/Entitlement/Service_Provider"
            private const val PID_PROVIDER = "https://uri.etsi.org/19475/Entitlement/PID_Provider"
        }
    }
