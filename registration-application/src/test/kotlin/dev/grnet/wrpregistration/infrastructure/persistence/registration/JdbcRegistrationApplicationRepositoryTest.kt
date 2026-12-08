package dev.grnet.wrpregistration.infrastructure.persistence.registration

import dev.grnet.wrpregistration.application.registration.NewRegistrationApplication
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQuery
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataIntegrityViolationException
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class JdbcRegistrationApplicationRepositoryTest
    @Autowired
    constructor(
        private val repository: JdbcRegistrationApplicationRepository,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        private val jsonMapper = JsonMapper.builder().build()

        private val organizationInternalId =
            UUID.fromString(
                "13b573d1-8577-4c37-b3d3-c434bd40a28d",
            )

        private val representativeInternalId =
            UUID.fromString(
                "461d58bc-830d-45ad-b81d-e060fb545135",
            )

        private val applicationId =
            UUID.fromString(
                "5f789f81-0066-43ef-b753-eb872a97f165",
            )

        private val targetRecordId =
            UUID.fromString(
                "37641dd0-83b0-4aa0-878f-9cafcb558791",
            )

        private val createdAt =
            Instant.parse("2026-10-30T10:00:00Z")

        private val updatedAt =
            Instant.parse("2026-10-30T11:00:00Z")

        @BeforeEach
        fun prepareDatabase() {
            jdbcTemplate.update(
                "DELETE FROM application_transitions",
            )
            jdbcTemplate.update("DELETE FROM applications")
            jdbcTemplate.update("DELETE FROM registration_records")
            jdbcTemplate.update("DELETE FROM representatives")
            jdbcTemplate.update("DELETE FROM organization_domains")
            jdbcTemplate.update("DELETE FROM organizations")

            insertOrganization()
            insertRepresentative()
            insertRegistrationRecord()
            insertApplication()
        }

        @Test
        fun `find returns application belonging to organization`() {
            val result =
                repository.findByIdForOrganization(
                    applicationId = applicationId,
                    organizationInternalId =
                    organizationInternalId,
                )

            assertEquals(
                RegistrationApplication(
                    id = applicationId,
                    organizationInternalId =
                    organizationInternalId,
                    intent = ApplicationIntent.REVOKE,
                    state = ApplicationState.PENDING,
                    wrpId = "wrp-acme",
                    submittedByInternalId =
                    representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                ),
                result,
            )
        }

        @Test
        fun `find returns null for different organization`() {
            val differentOrganizationId =
                UUID.fromString(
                    "07512c1c-18db-43bc-9418-25cd73ef5712",
                )

            val result =
                repository.findByIdForOrganization(
                    applicationId = applicationId,
                    organizationInternalId =
                    differentOrganizationId,
                )

            assertNull(result)
        }

        @Test
        fun `findAll returns only applications of requested organization`() {
            val page =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                    ),
                )

            assertEquals(1L, page.total)
            assertEquals(50, page.limit)
            assertEquals(0, page.offset)
            assertEquals(
                listOf(applicationId),
                page.items.map { application ->
                    application.id
                },
            )

            val differentOrganizationPage =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId =
                            UUID.fromString(
                                "07512c1c-18db-43bc-9418-25cd73ef5712",
                            ),
                    ),
                )

            assertEquals(0L, differentOrganizationPage.total)
            assertTrue(differentOrganizationPage.items.isEmpty())
        }

        @Test
        fun `findAll filters applications by state and intent`() {
            val matchingPage =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                        state = ApplicationState.PENDING,
                        intent = ApplicationIntent.REVOKE,
                    ),
                )

            assertEquals(1L, matchingPage.total)
            assertEquals(
                listOf(applicationId),
                matchingPage.items.map { it.id },
            )

            val differentStatePage =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                        state = ApplicationState.WITHDRAWN,
                    ),
                )

            assertEquals(0L, differentStatePage.total)
            assertTrue(differentStatePage.items.isEmpty())

            val differentIntentPage =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                        intent = ApplicationIntent.CREATE,
                    ),
                )

            assertEquals(0L, differentIntentPage.total)
            assertTrue(differentIntentPage.items.isEmpty())
        }

        @Test
        fun `findAll orders and paginates applications`() {
            val olderApplicationId =
                UUID.fromString(
                    "6414332a-8da6-4312-b3d3-a320525ef302",
                )
            val newerApplicationId =
                UUID.fromString(
                    "a29a68c2-bae4-4428-845b-59909f2ca621",
                )

            insertApplication(
                newApplicationId = olderApplicationId,
                wrpId = "wrp-older",
                applicationCreatedAt =
                    Instant.parse("2026-10-30T09:00:00Z"),
                applicationUpdatedAt =
                    Instant.parse("2026-10-30T09:00:00Z"),
            )
            insertApplication(
                newApplicationId = newerApplicationId,
                wrpId = "wrp-newer",
                applicationCreatedAt =
                    Instant.parse("2026-10-30T12:00:00Z"),
                applicationUpdatedAt =
                    Instant.parse("2026-10-30T12:00:00Z"),
            )

            val page =
                repository.findAll(
                    RegistrationApplicationQuery(
                        organizationInternalId = organizationInternalId,
                        limit = 1,
                        offset = 1,
                    ),
                )

            assertEquals(3L, page.total)
            assertEquals(1, page.limit)
            assertEquals(1, page.offset)
            assertEquals(
                listOf(applicationId),
                page.items.map { it.id },
            )
        }

        @Test
        fun `findPendingSubmittedBefore lists due pending applications oldest first`() {
            val due = UUID.fromString("6414332a-8da6-4312-b3d3-a320525ef302")
            val notDue = UUID.fromString("a29a68c2-bae4-4428-845b-59909f2ca621")
            val withdrawn = UUID.fromString("0b5e3c1e-9f8d-4a39-9d43-6f1c2a7e5b10")
            insertApplication(
                newApplicationId = due,
                wrpId = "wrp-due",
                applicationCreatedAt = Instant.parse("2026-10-30T07:00:00Z"),
                applicationUpdatedAt = Instant.parse("2026-10-30T07:00:00Z"),
            )
            insertApplication(
                newApplicationId = notDue,
                wrpId = "wrp-not-due",
                applicationCreatedAt = Instant.parse("2026-10-30T12:00:00Z"),
                applicationUpdatedAt = Instant.parse("2026-10-30T12:00:00Z"),
            )
            insertApplication(
                newApplicationId = withdrawn,
                wrpId = "wrp-withdrawn",
                applicationCreatedAt = Instant.parse("2026-10-30T06:00:00Z"),
                applicationUpdatedAt = Instant.parse("2026-10-30T06:00:00Z"),
            )
            jdbcTemplate.update(
                "UPDATE applications SET state = 'withdrawn', decided_at = updated_at WHERE id = ?",
                withdrawn,
            )

            val result =
                repository.findPendingSubmittedBefore(
                    submittedBefore = Instant.parse("2026-10-30T11:00:00Z"),
                    limit = 10,
                )

            assertEquals(listOf(due, applicationId), result.map { it.id })
            assertEquals(
                listOf(due),
                repository
                    .findPendingSubmittedBefore(Instant.parse("2026-10-30T11:00:00Z"), limit = 1)
                    .map { it.id },
            )
        }

        @Test
        fun `findPendingForWrpId lists the pending applications for one WRP ID oldest first`() {
            val older = UUID.fromString("6414332a-8da6-4312-b3d3-a320525ef302")
            val otherWrp = UUID.fromString("a29a68c2-bae4-4428-845b-59909f2ca621")
            val withdrawn = UUID.fromString("0b5e3c1e-9f8d-4a39-9d43-6f1c2a7e5b10")
            insertApplication(
                newApplicationId = older,
                applicationCreatedAt = Instant.parse("2026-10-30T07:00:00Z"),
                applicationUpdatedAt = Instant.parse("2026-10-30T07:00:00Z"),
            )
            insertApplication(newApplicationId = otherWrp, wrpId = "wrp-other")
            insertApplication(newApplicationId = withdrawn)
            jdbcTemplate.update(
                "UPDATE applications SET state = 'withdrawn', decided_at = updated_at WHERE id = ?",
                withdrawn,
            )

            assertEquals(
                listOf(older, applicationId),
                repository.findPendingForWrpId(organizationInternalId, "wrp-acme").map { it.id },
            )
            assertEquals(
                emptyList(),
                repository.findPendingForWrpId(UUID.randomUUID(), "wrp-acme"),
            )
        }

        @Test
        fun `create atomically persists application data hash and initial transition`() {
            val newApplicationId =
                UUID.fromString(
                    "ed35cfa7-7500-4f61-ad09-636fa35947ae",
                )
            val canonicalData =
                "{\"identifier\":[{\"identifier\":\"wrp-new\"}]}"
            val change =
                RegistrationApplication.create(
                    id = newApplicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    wrpId = "wrp-new",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                )

            repository.create(
                NewRegistrationApplication(
                    stateChange = change,
                    targetRecordId = null,
                    canonicalDataJson = canonicalData,
                ),
            )

            val persisted =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = newApplicationId,
                        organizationInternalId = organizationInternalId,
                    ),
                )
            assertEquals(change.application, persisted)

            val persistedIdentifier =
                jdbcTemplate.queryForObject(
                    """
                    SELECT data->'identifier'->0->>'identifier'
                    FROM applications
                    WHERE id = ?
                    """.trimIndent(),
                    String::class.java,
                    newApplicationId,
                )
            assertEquals("wrp-new", persistedIdentifier)

            val persistedHash =
                jdbcTemplate.queryForObject(
                    """
                    SELECT encode(data_sha256, 'hex')
                    FROM applications
                    WHERE id = ?
                    """.trimIndent(),
                    String::class.java,
                    newApplicationId,
                )
            assertEquals(
                sha256Hex(canonicalData),
                persistedHash,
            )

            assertEquals(
                listOf(change.transition),
                repository.findApplicationHistory(
                    applicationId = newApplicationId,
                    organizationInternalId = organizationInternalId,
                ),
            )

            assertEquals(
                jsonMapper.readTree(canonicalData),
                jsonMapper.readTree(
                    checkNotNull(
                        repository.findApplicationDataJson(
                            applicationId = newApplicationId,
                            organizationInternalId =
                            organizationInternalId,
                        ),
                    ),
                ),
            )
        }

        @Test
        fun `create persists revoke target without submitted data`() {
            val newApplicationId =
                UUID.fromString(
                    "f160ee12-6c77-4a58-8478-1004c1521485",
                )
            val change =
                RegistrationApplication.create(
                    id = newApplicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.REVOKE,
                    wrpId = "wrp-existing",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                )

            repository.create(
                NewRegistrationApplication(
                    stateChange = change,
                    targetRecordId = targetRecordId,
                    canonicalDataJson = null,
                ),
            )

            val row =
                jdbcTemplate.queryForMap(
                    """
                    SELECT target_record, data, data_sha256
                    FROM applications
                    WHERE id = ?
                    """.trimIndent(),
                    newApplicationId,
                )
            assertEquals(targetRecordId, row["target_record"])
            assertNull(row["data"])
            assertNull(row["data_sha256"])

            assertNull(
                repository.findApplicationDataJson(
                    applicationId = newApplicationId,
                    organizationInternalId = organizationInternalId,
                ),
            )
        }

        @Test
        fun `findApplicationDataJson hides data from different organization`() {
            val newApplicationId =
                UUID.fromString(
                    "b93b27d8-f669-4ba5-ac50-a2ce986ac026",
                )
            val canonicalData =
                "{\"identifier\":[{\"identifier\":\"wrp-private\"}]}"
            val change =
                RegistrationApplication.create(
                    id = newApplicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    wrpId = "wrp-private",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                )
            repository.create(
                NewRegistrationApplication(
                    stateChange = change,
                    targetRecordId = null,
                    canonicalDataJson = canonicalData,
                ),
            )

            val result =
                repository.findApplicationDataJson(
                    applicationId = newApplicationId,
                    organizationInternalId =
                        UUID.fromString(
                            "07512c1c-18db-43bc-9418-25cd73ef5712",
                        ),
                )

            assertNull(result)
        }

        @Test
        fun `create rejects unknown target record`() {
            val newApplicationId =
                UUID.fromString(
                    "37491f55-981d-4d51-a38b-c8362bbf30dd",
                )
            val unknownTargetRecordId =
                UUID.fromString(
                    "a74a7c61-f055-48d9-a279-adf639202bfd",
                )
            val change =
                RegistrationApplication.create(
                    id = newApplicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.REVOKE,
                    wrpId = "wrp-unknown",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                )

            assertFailsWith<DataIntegrityViolationException> {
                repository.create(
                    NewRegistrationApplication(
                        stateChange = change,
                        targetRecordId = unknownTargetRecordId,
                        canonicalDataJson = null,
                    ),
                )
            }

            val applicationCount =
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM applications WHERE id = ?",
                    Int::class.javaObjectType,
                    newApplicationId,
                )
            assertEquals(0, applicationCount)
        }

        @Test
        fun `create rolls back application when initial transition fails`() {
            val newApplicationId =
                UUID.fromString(
                    "40c04f62-2e54-42cb-a05f-c8ff61dc3408",
                )
            val unknownRepresentativeId =
                UUID.fromString(
                    "c89954ed-777d-4e4d-95f8-058af08de901",
                )
            val application =
                RegistrationApplication(
                    id = newApplicationId,
                    organizationInternalId = organizationInternalId,
                    intent = ApplicationIntent.CREATE,
                    state = ApplicationState.PENDING,
                    wrpId = "wrp-rollback",
                    submittedByInternalId = representativeInternalId,
                    submittedByName = "Maria Example",
                    createdAt = createdAt,
                    updatedAt = createdAt,
                )
            val change =
                dev.grnet.wrpregistration.domain.registration.ApplicationStateChange(
                    application = application,
                    transition =
                        ApplicationTransition(
                            from = null,
                            to = ApplicationState.PENDING,
                            at = createdAt,
                            actor =
                                ApplicationTransitionActor.Representative(
                                    unknownRepresentativeId,
                                ),
                        ),
                )

            assertFailsWith<DataIntegrityViolationException> {
                repository.create(
                    NewRegistrationApplication(
                        stateChange = change,
                        targetRecordId = null,
                        canonicalDataJson = "{}",
                    ),
                )
            }

            val applicationCount =
                jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM applications WHERE id = ?",
                    Int::class.javaObjectType,
                    newApplicationId,
                )
            assertEquals(0, applicationCount)
        }

        @Test
        fun `findApplicationHistory returns transitions in chronological order`() {
            val initialTransitionAt = createdAt
            val withdrawnAt =
                Instant.parse("2026-10-30T12:00:00Z")
            insertRepresentativeTransition(
                from = null,
                to = ApplicationState.PENDING,
                at = initialTransitionAt,
            )

            val application =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = applicationId,
                        organizationInternalId =
                        organizationInternalId,
                    ),
                )
            val withdrawal =
                application.withdraw(
                    withdrawnAt = withdrawnAt,
                    actor =
                        ApplicationTransitionActor.Representative(
                            representativeInternalId,
                        ),
                )
            assertTrue(repository.applyStateChange(withdrawal))

            val history =
                repository.findApplicationHistory(
                    applicationId = applicationId,
                    organizationInternalId = organizationInternalId,
                )

            assertEquals(
                listOf(
                    ApplicationTransition(
                        from = null,
                        to = ApplicationState.PENDING,
                        at = initialTransitionAt,
                        actor =
                            ApplicationTransitionActor.Representative(
                                representativeInternalId,
                            ),
                    ),
                    withdrawal.transition,
                ),
                history,
            )
        }

        @Test
        fun `findApplicationHistory maps registrar actor`() {
            val rejectedAt =
                Instant.parse("2026-10-30T12:00:00Z")
            insertRegistrarTransition(
                from = ApplicationState.PENDING,
                to = ApplicationState.REJECTED,
                at = rejectedAt,
                registrar = "Registry Officer",
            )

            val history =
                repository.findApplicationHistory(
                    applicationId = applicationId,
                    organizationInternalId = organizationInternalId,
                )

            assertEquals(
                listOf(
                    ApplicationTransition(
                        from = ApplicationState.PENDING,
                        to = ApplicationState.REJECTED,
                        at = rejectedAt,
                        actor =
                            ApplicationTransitionActor.Registrar(
                                "Registry Officer",
                            ),
                    ),
                ),
                history,
            )
        }

        @Test
        fun `findApplicationHistory returns empty for different organization`() {
            insertRepresentativeTransition(
                from = null,
                to = ApplicationState.PENDING,
                at = createdAt,
            )

            val history =
                repository.findApplicationHistory(
                    applicationId = applicationId,
                    organizationInternalId =
                        UUID.fromString(
                            "07512c1c-18db-43bc-9418-25cd73ef5712",
                        ),
                )

            assertTrue(history.isEmpty())
        }

        @Test
        fun `applyStateChange updates application and inserts transition`() {
            val application =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = applicationId,
                        organizationInternalId =
                        organizationInternalId,
                    ),
                )
            val withdrawnAt =
                Instant.parse("2026-10-30T12:00:00Z")
            val change =
                application.withdraw(
                    withdrawnAt = withdrawnAt,
                    actor =
                        ApplicationTransitionActor.Representative(
                            representativeInternalId,
                        ),
                )

            val applied = repository.applyStateChange(change)

            assertTrue(applied)

            val persistedApplication =
                repository.findByIdForOrganization(
                    applicationId = applicationId,
                    organizationInternalId =
                    organizationInternalId,
                )

            assertEquals(
                change.application,
                persistedApplication,
            )

            val transition =
                jdbcTemplate.queryForMap(
                    """
                    SELECT
                        from_state,
                        to_state,
                        at,
                        actor_type,
                        actor,
                        registrar
                    FROM application_transitions
                    WHERE application = ?
                    """.trimIndent(),
                    applicationId,
                )

            assertEquals(
                "pending",
                transition["from_state"].toString(),
            )
            assertEquals(
                "withdrawn",
                transition["to_state"].toString(),
            )

            val persistedTransitionAt =
                jdbcTemplate.queryForObject(
                    """
                    SELECT at
                    FROM application_transitions
                    WHERE application = ?
                    """.trimIndent(),
                    OffsetDateTime::class.java,
                    applicationId,
                )

            assertEquals(
                withdrawnAt,
                persistedTransitionAt?.toInstant(),
            )
            assertEquals(
                "representative",
                transition["actor_type"].toString(),
            )
            assertEquals(
                representativeInternalId,
                transition["actor"],
            )
            assertNull(transition["registrar"])
        }

        @Test
        fun `applyStateChange returns false for stale state`() {
            val application =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = applicationId,
                        organizationInternalId =
                        organizationInternalId,
                    ),
                )
            val change =
                application.withdraw(
                    withdrawnAt =
                        Instant.parse("2026-10-30T12:00:00Z"),
                    actor =
                        ApplicationTransitionActor.Representative(
                            representativeInternalId,
                        ),
                )

            assertTrue(repository.applyStateChange(change))
            assertFalse(repository.applyStateChange(change))

            val transitionCount =
                jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM application_transitions
                    WHERE application = ?
                    """.trimIndent(),
                    Int::class.javaObjectType,
                    applicationId,
                )

            assertEquals(1, transitionCount)
        }

        @Test
        fun `applyStateChange rolls back update when transition insert fails`() {
            val application =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = applicationId,
                        organizationInternalId =
                        organizationInternalId,
                    ),
                )
            val unknownRepresentativeId =
                UUID.fromString(
                    "c89954ed-777d-4e4d-95f8-058af08de901",
                )
            val change =
                application.withdraw(
                    withdrawnAt =
                        Instant.parse("2026-10-30T12:00:00Z"),
                    actor =
                        ApplicationTransitionActor.Representative(
                            unknownRepresentativeId,
                        ),
                )

            assertFailsWith<DataIntegrityViolationException> {
                repository.applyStateChange(change)
            }

            val persistedApplication =
                checkNotNull(
                    repository.findByIdForOrganization(
                        applicationId = applicationId,
                        organizationInternalId =
                        organizationInternalId,
                    ),
                )

            assertEquals(
                ApplicationState.PENDING,
                persistedApplication.state,
            )
            assertEquals(updatedAt, persistedApplication.updatedAt)

            val transitionCount =
                jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM application_transitions
                    WHERE application = ?
                    """.trimIndent(),
                    Int::class.javaObjectType,
                    applicationId,
                )

            assertEquals(0, transitionCount)
        }

        private fun insertOrganization() {
            jdbcTemplate.update(
                """
                INSERT INTO organizations (
                    id,
                    organization_id,
                    name
                )
                VALUES (?, ?, ?)
                """.trimIndent(),
                organizationInternalId,
                "org-acme",
                "ACME Greece",
            )
        }

        private fun insertRepresentative() {
            val representativeCreatedAt =
                Instant.parse("2026-10-30T08:00:00Z")
            val joinedAt =
                Instant.parse("2026-10-30T09:00:00Z")

            jdbcTemplate.update(
                """
                INSERT INTO representatives (
                    id,
                    keycloak_id,
                    email,
                    first_name,
                    last_name,
                    email_verified,
                    active,
                    organization,
                    joined_at,
                    created_at,
                    updated_at,
                    synced_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                representativeInternalId,
                UUID.fromString(
                    "b86f2680-6b7c-4830-9025-0358724ab12f",
                ),
                "representative@example.com",
                "Maria",
                "Example",
                true,
                true,
                organizationInternalId,
                joinedAt.atOffset(ZoneOffset.UTC),
                representativeCreatedAt.atOffset(
                    ZoneOffset.UTC,
                ),
                joinedAt.atOffset(ZoneOffset.UTC),
                joinedAt.atOffset(ZoneOffset.UTC),
            )
        }

        private fun insertRegistrationRecord() {
            jdbcTemplate.update(
                """
                INSERT INTO registration_records (
                    id,
                    wrp_id,
                    organization,
                    state,
                    published_at,
                    updated_at
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    CAST(? AS record_state),
                    ?,
                    ?
                )
                """.trimIndent(),
                targetRecordId,
                "wrp-acme",
                organizationInternalId,
                "published",
                createdAt.atOffset(ZoneOffset.UTC),
                updatedAt.atOffset(ZoneOffset.UTC),
            )
        }

        private fun insertApplication(
            newApplicationId: UUID = applicationId,
            wrpId: String = "wrp-acme",
            applicationCreatedAt: Instant = createdAt,
            applicationUpdatedAt: Instant = updatedAt,
        ) {
            jdbcTemplate.update(
                """
                INSERT INTO applications (
                    id,
                    organization,
                    intent,
                    state,
                    wrp_id,
                    target_record,
                    submitted_by,
                    submitted_by_name,
                    created_at,
                    updated_at
                )
                VALUES (
                    ?,
                    ?,
                    CAST(? AS application_intent),
                    CAST(? AS application_state),
                    ?,
                    ?,
                    ?,
                    ?,
                    ?,
                    ?
                )
                """.trimIndent(),
                newApplicationId,
                organizationInternalId,
                "revoke",
                "pending",
                wrpId,
                targetRecordId,
                representativeInternalId,
                "Maria Example",
                applicationCreatedAt.atOffset(ZoneOffset.UTC),
                applicationUpdatedAt.atOffset(ZoneOffset.UTC),
            )
        }

        private fun insertRepresentativeTransition(
            from: ApplicationState?,
            to: ApplicationState,
            at: Instant,
        ) {
            jdbcTemplate.update(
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
                    ?,
                    CAST(? AS application_state),
                    CAST(? AS application_state),
                    ?,
                    CAST(? AS actor_type),
                    ?,
                    NULL
                )
                """.trimIndent(),
                applicationId,
                from?.name?.lowercase(),
                to.name.lowercase(),
                at.atOffset(ZoneOffset.UTC),
                "representative",
                representativeInternalId,
            )
        }

        private fun insertRegistrarTransition(
            from: ApplicationState,
            to: ApplicationState,
            at: Instant,
            registrar: String,
        ) {
            jdbcTemplate.update(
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
                    ?,
                    CAST(? AS application_state),
                    CAST(? AS application_state),
                    ?,
                    CAST(? AS actor_type),
                    NULL,
                    ?
                )
                """.trimIndent(),
                applicationId,
                from.name.lowercase(),
                to.name.lowercase(),
                at.atOffset(ZoneOffset.UTC),
                "registrar",
                registrar,
            )
        }

        private fun sha256Hex(value: String): String =
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte ->
                    "%02x".format(byte.toInt() and 0xff)
                }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres =
                PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
