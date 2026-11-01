package com.example.wrpregistration.application.record

import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.domain.representatives.Representative
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class ControlledRegistrationRecordServiceTest {

    private val representativeKeycloakId = UUID.fromString(
        "b86f2680-6b7c-4830-9025-0358724ab12f",
    )
    private val organizationInternalId = UUID.fromString(
        "bfb13784-cab7-4de8-8298-558ee6880400",
    )

    @Test
    fun `lists records scoped to representative organization`() {
        val expectedPage = ControlledRegistrationRecordPage(
            items = emptyList(),
            total = 7,
            limit = 20,
            offset = 5,
        )
        val recordRepository =
            FakeControlledRegistrationRecordQueryRepository(
                result = expectedPage,
            )
        val representativeRepository = FakeRepresentativeRepository(
            representative = representative(organizationInternalId),
        )
        val service = ControlledRegistrationRecordService(
            recordQueryRepository = recordRepository,
            representativeRepository = representativeRepository,
        )

        val result = service.list(
            ListControlledRegistrationRecordsQuery(
                representativeKeycloakId = representativeKeycloakId,
                limit = 20,
                offset = 5,
            ),
        )

        assertEquals(expectedPage, result)
        assertEquals(
            representativeKeycloakId,
            representativeRepository.requestedKeycloakId,
        )
        assertEquals(
            ControlledRegistrationRecordQuery(
                organizationInternalId = organizationInternalId,
                limit = 20,
                offset = 5,
            ),
            recordRepository.requestedQuery,
        )
    }

    @Test
    fun `denies unknown representative before record query`() {
        val recordRepository =
            FakeControlledRegistrationRecordQueryRepository()
        val service = ControlledRegistrationRecordService(
            recordQueryRepository = recordRepository,
            representativeRepository =
                FakeRepresentativeRepository(representative = null),
        )

        val exception =
            assertFailsWith<ControlledRegistrationRecordAccessDenied> {
                service.list(
                    ListControlledRegistrationRecordsQuery(
                        representativeKeycloakId =
                            representativeKeycloakId,
                    ),
                )
            }

        assertEquals(
            representativeKeycloakId,
            exception.representativeKeycloakId,
        )
        assertNull(recordRepository.requestedQuery)
    }

    @Test
    fun `denies representative without organization before record query`() {
        val recordRepository =
            FakeControlledRegistrationRecordQueryRepository()
        val service = ControlledRegistrationRecordService(
            recordQueryRepository = recordRepository,
            representativeRepository = FakeRepresentativeRepository(
                representative = representative(
                    organizationInternalId = null,
                ),
            ),
        )

        assertFailsWith<ControlledRegistrationRecordAccessDenied> {
            service.list(
                ListControlledRegistrationRecordsQuery(
                    representativeKeycloakId =
                        representativeKeycloakId,
                ),
            )
        }

        assertNull(recordRepository.requestedQuery)
    }

    private fun representative(
        organizationInternalId: UUID?,
    ): Representative =
        Representative(
            internalID = UUID.fromString(
                "25fb5a53-9db8-4d30-a970-6242b78bf417",
            ),
            keycloakID = representativeKeycloakId,
            email = "representative@example.com",
            firstName = "Maria",
            lastName = "Example",
            orgInternalId = organizationInternalId,
            joinedAt = organizationInternalId?.let {
                Instant.parse("2026-10-30T09:00:00Z")
            },
            createdAt = Instant.parse("2026-10-30T08:00:00Z"),
            updatedAt = Instant.parse("2026-10-30T09:00:00Z"),
            syncedAt = Instant.parse("2026-10-30T09:00:00Z"),
        )
}

private class FakeControlledRegistrationRecordQueryRepository(
    private val result: ControlledRegistrationRecordPage =
        ControlledRegistrationRecordPage(
            items = emptyList(),
            total = 0,
            limit = 50,
            offset = 0,
        ),
) : ControlledRegistrationRecordQueryRepository {

    var requestedQuery: ControlledRegistrationRecordQuery? = null
        private set

    override fun findAll(
        query: ControlledRegistrationRecordQuery,
    ): ControlledRegistrationRecordPage {
        requestedQuery = query
        return result
    }
}

private class FakeRepresentativeRepository(
    private val representative: Representative?,
) : RepresentativeRepository {

    var requestedKeycloakId: UUID? = null
        private set

    override fun existsByEmail(
        email: String,
    ): Boolean = error("Not used by controlled-record queries")

    override fun findByEmail(email: String): Representative? = error("Not used by controlled-record queries")

    override fun findByKeycloakId(
        keycloakId: UUID,
    ): Representative? {
        requestedKeycloakId = keycloakId
        return representative
    }

    override fun findRepresentativesByOrganizationId(
        orgInternalId: UUID,
    ): List<Representative> = emptyList()

    override fun findByInternalIdForUpdate(
        internalId: UUID,
    ): Representative? = representative?.takeIf {
        it.internalID == internalId
    }

    override fun save(
        representative: Representative,
    ) = error("Not used by controlled-record listing")
}
