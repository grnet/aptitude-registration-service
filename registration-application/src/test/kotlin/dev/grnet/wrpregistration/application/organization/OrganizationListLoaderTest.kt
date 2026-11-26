package dev.grnet.wrpregistration.application.organization

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OrganizationListLoaderTest {
    private var written: List<OrganizationImportRow>? = null
    private val writer = OrganizationListWriter { written = it }

    private fun loaderFor(vararg rows: OrganizationImportRow) = OrganizationListLoader({ rows.toList() }, writer)

    @Test
    fun `writes the list with normalized domains`() {
        val count = loaderFor(OrganizationImportRow("org-grnet", "GRNET", listOf("GRNET.gr"))).load()

        assertEquals(1, count)
        assertEquals(listOf(OrganizationImportRow("org-grnet", "GRNET", listOf("grnet.gr"))), written)
    }

    @Test
    fun `rejects a domain that belongs to two Organizations`() {
        assertFailsWith<IllegalArgumentException> {
            loaderFor(
                OrganizationImportRow("org-a", "A", listOf("shared.example")),
                OrganizationImportRow("org-b", "B", listOf("Shared.example")),
            ).load()
        }
        assertNull(written)
    }

    @Test
    fun `rejects a duplicate Organization ID`() {
        assertFailsWith<IllegalArgumentException> {
            loaderFor(
                OrganizationImportRow("org-a", "A", listOf("a.example")),
                OrganizationImportRow("org-a", "A again", listOf("b.example")),
            ).load()
        }
        assertNull(written)
    }

    @Test
    fun `rejects an Organization without a domain`() {
        assertFailsWith<IllegalArgumentException> {
            loaderFor(OrganizationImportRow("org-a", "A", emptyList())).load()
        }
        assertNull(written)
    }

    @Test
    fun `rejects an empty list`() {
        assertFailsWith<IllegalArgumentException> { loaderFor().load() }
        assertNull(written)
    }
}
