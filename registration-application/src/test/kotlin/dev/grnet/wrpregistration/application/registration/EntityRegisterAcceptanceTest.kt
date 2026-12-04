package dev.grnet.wrpregistration.application.registration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQuery
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import org.erdtman.jcs.JsonCanonicalizer
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Accepts create, edit and revoke applications against a real database
 * and checks the records, versions and intended uses they leave behind.
 */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties = ["wrp.registry-uri=https://register.example/api/v1"])
class EntityRegisterAcceptanceTest
    @Autowired
    constructor(
        private val service: RegistrationApplicationService,
        private val applicationRepository: RegistrationApplicationRepository,
        private val entityRegisterUpdater: EntityRegisterUpdater,
        private val eventJournal: EventJournal,
        private val recordQueries: ControlledRegistrationRecordQueryRepository,
        private val transactionTemplate: TransactionTemplate,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        private val jsonMapper = JsonMapper.builder().build()

        @Test
        fun `create publishes, edit adds a version, revoke removes`() {
            val keycloakId = member("org-cycle")

            // create with two intended uses
            val create = submitCreate(keycloakId, "wrp-cycle", listOf(use("Age check"), use("Login")))
            accept(create)

            val record = publishedRecord("wrp-cycle")
            val v1 = currentData(record)
            assertEquals("https://register.example/api/v1", v1.get("registryURI").asString())
            val uses1 = v1.get("intendedUse").toList()
            assertEquals(2, uses1.size)
            uses1.forEach {
                assertNotNull(it.get("intendedUseIdentifier"))
                assertEquals(acceptanceDate().toString(), it.get("createdAt").asString())
            }
            val (ageCheck, login) = uses1.map { it.get("intendedUseIdentifier").asString() }
            assertEquals(1, versionCount(record))
            val organization =
                jdbcTemplate.queryForObject("SELECT organization FROM registration_records WHERE id = ?", UUID::class.java, record)!!
            val controlled = recordQueries.findAll(ControlledRegistrationRecordQuery(organization)).items.single()
            assertEquals("wrp-cycle", controlled.wrpId)
            assertEquals("org-cycle", controlled.organizationId)
            assertEquals(2, activeUses(record))

            // edit: keep "Age check" unchanged, modify "Login", drop nothing else, add "Payments"
            val edit =
                submitEdit(
                    keycloakId,
                    "wrp-cycle",
                    listOf(use("Age check", ageCheck), use("Login with wallet", login), use("Payments")),
                )
            accept(edit)

            val v2 = currentData(record)
            assertEquals(2, versionCount(record))
            val uses2 = v2.get("intendedUse").associateBy { it.get("intendedUseIdentifier").asString() }
            assertEquals(3, uses2.size)
            assertEquals(
                "Login with wallet",
                uses2
                    .getValue(login)
                    .get("purpose")[0]
                    .get("content")
                    .asString(),
            )
            assertEquals(3, activeUses(record))
            assertEquals(1, modifiedInVersion(record, 2))

            // edit again, leaving out "Login": it ends but stays in the data
            val edit2 =
                submitEdit(
                    keycloakId,
                    "wrp-cycle",
                    listOf(use("Age check", ageCheck)) +
                        uses2.filterKeys { it != ageCheck && it != login }.values.map { stripRegisterFields(it) },
                )
            accept(edit2)

            val v3 = currentData(record)
            val ended = v3.get("intendedUse").single { it.get("intendedUseIdentifier").asString() == login }
            assertEquals(acceptanceDate().toString(), ended.get("revokedAt").asString())
            assertEquals(2, activeUses(record))

            // revoke
            val revoke = submitRevoke(keycloakId, "wrp-cycle")
            accept(revoke)

            assertEquals("removed", recordState(record))
            assertEquals(0, activeUses(record))
            assertNull(
                jdbcTemplate
                    .queryForList(
                        "SELECT id FROM registration_records WHERE wrp_id = 'wrp-cycle' AND state = 'published'",
                        UUID::class.java,
                    ).firstOrNull(),
            )
            assertEquals(
                listOf("record.published", "record.edited", "record.edited", "record.removed"),
                jdbcTemplate.queryForList(
                    "SELECT action FROM audit_log WHERE record = ? ORDER BY id",
                    String::class.java,
                    record,
                ),
            )
        }

        @Test
        fun `a second create for a published OE ID is refused and stays pending`() {
            val keycloakId = member("org-twice")
            val first = submitCreate(keycloakId, "wrp-twice", listOf(use("Login")))
            val second = submitCreate(keycloakId, "wrp-twice", listOf(use("Login")))
            accept(first)

            assertFailsWith<ApplicationAcceptanceRefused> { accept(second) }

            assertEquals("pending", applicationState(second))
            assertEquals(
                1,
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM registration_records WHERE wrp_id = 'wrp-twice'",
                    Int::class.javaObjectType,
                ),
            )
        }

        private fun acceptance() =
            AutomaticApplicationAcceptance(
                applicationRepository = applicationRepository,
                entityRegisterUpdater = entityRegisterUpdater,
                eventJournal = eventJournal,
                clock = Clock.fixed(acceptedAt, ZoneOffset.UTC),
                acceptAfter = Duration.ZERO,
                batchSize = 100,
            )

        private val acceptedAt: Instant = Instant.now().plus(Duration.ofMinutes(10))

        private fun acceptanceDate(): LocalDate = acceptedAt.atOffset(ZoneOffset.UTC).toLocalDate()

        private fun accept(applicationId: UUID) {
            transactionTemplate.executeWithoutResult {
                val application = acceptance().dueApplications().single { it.id == applicationId }
                acceptance().accept(application)
            }
        }

        private fun use(
            purpose: String,
            identifier: String? = null,
        ): Map<String, Any> =
            buildMap {
                identifier?.let { put("intendedUseIdentifier", it) }
                put("purpose", listOf(mapOf("lang" to "en", "content" to purpose)))
            }

        private fun stripRegisterFields(use: JsonNode): Map<String, Any> =
            use(
                purpose = use.get("purpose")[0].get("content").asString(),
                identifier = use.get("intendedUseIdentifier").asString(),
            )

        private fun data(
            wrpId: String,
            uses: List<Map<String, Any>>,
        ): RegistrationApplicationData {
            val json =
                jsonMapper.writeValueAsString(
                    mapOf("identifier" to listOf(mapOf("identifier" to wrpId)), "intendedUse" to uses),
                )
            return RegistrationApplicationData(JsonCanonicalizer(json).encodedString, setOf(wrpId))
        }

        private fun submitCreate(
            keycloakId: UUID,
            wrpId: String,
            uses: List<Map<String, Any>>,
        ): UUID = service.submit(SubmitRegistrationApplicationCommand.Create(keycloakId, wrpId, data(wrpId, uses))).application.id

        private fun submitEdit(
            keycloakId: UUID,
            wrpId: String,
            uses: List<Map<String, Any>>,
        ): UUID = service.submit(SubmitRegistrationApplicationCommand.Edit(keycloakId, wrpId, data(wrpId, uses))).application.id

        private fun submitRevoke(
            keycloakId: UUID,
            wrpId: String,
        ): UUID = service.submit(SubmitRegistrationApplicationCommand.Revoke(keycloakId, wrpId)).application.id

        private fun member(organizationId: String): UUID {
            val organization = UUID.randomUUID()
            jdbcTemplate.update(
                "INSERT INTO organizations (id, organization_id, name) VALUES (?, ?, ?)",
                organization,
                organizationId,
                organizationId,
            )
            val keycloakId = UUID.randomUUID()
            jdbcTemplate.update(
                """
                INSERT INTO representatives
                    (id, keycloak_id, email, first_name, last_name, email_verified, organization, joined_at)
                VALUES (?, ?, ?, 'Maria', 'Example', true, ?, now())
                """.trimIndent(),
                UUID.randomUUID(),
                keycloakId,
                "maria@$organizationId.example",
                organization,
            )
            return keycloakId
        }

        private fun publishedRecord(wrpId: String): UUID =
            jdbcTemplate.queryForObject(
                "SELECT id FROM registration_records WHERE wrp_id = ? AND state = 'published'",
                UUID::class.java,
                wrpId,
            )!!

        private fun currentData(record: UUID): JsonNode =
            jsonMapper.readTree(
                jdbcTemplate.queryForObject(
                    """
                    SELECT version.data::text FROM registration_records record
                    JOIN record_versions version ON version.id = record.current_version
                    WHERE record.id = ?
                    """.trimIndent(),
                    String::class.java,
                    record,
                ),
            )

        private fun versionCount(record: UUID): Int =
            jdbcTemplate.queryForObject("SELECT COUNT(*) FROM record_versions WHERE record = ?", Int::class.javaObjectType, record)!!

        private fun activeUses(record: UUID): Int =
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM intended_uses WHERE record = ? AND revoked_at IS NULL",
                Int::class.javaObjectType,
                record,
            )!!

        private fun modifiedInVersion(
            record: UUID,
            version: Int,
        ): Int =
            jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM intended_uses iu
                JOIN record_versions version ON version.id = iu.last_modified_version
                WHERE iu.record = ? AND version.version = ? AND iu.first_version <> iu.last_modified_version
                """.trimIndent(),
                Int::class.javaObjectType,
                record,
                version,
            )!!

        private fun recordState(record: UUID): String =
            jdbcTemplate.queryForObject("SELECT state::text FROM registration_records WHERE id = ?", String::class.java, record)!!

        private fun applicationState(application: UUID): String =
            jdbcTemplate.queryForObject("SELECT state::text FROM applications WHERE id = ?", String::class.java, application)!!

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
