package dev.grnet.wrpregistration.presentation.cli

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TrustListAdminArgumentsTest {
    @Test
    fun `parses supported modes`() {
        assertEquals("--sync", TrustListAdminArguments.parse(arrayOf("--sync")).mode)
        assertEquals("--list", TrustListAdminArguments.parse(arrayOf("--list")).mode)
        val add =
            TrustListAdminArguments.parse(
                arrayOf("--add-domain", "--organization-id", "org-siros", "--domain", "siros.org", "--operator", "admin"),
            )
        assertEquals("org-siros", add.organizationId)
        assertEquals("siros.org", add.domain)
    }

    @Test
    fun `rejects invalid and ambiguous arguments`() {
        listOf(
            emptyArray(),
            arrayOf("--sync", "--list"),
            arrayOf("--unknown"),
            arrayOf("--list", "--domain", "siros.org"),
            arrayOf("--add-domain", "--organization-id", "org-siros"),
            arrayOf("--add-domain", "--domain", "--operator"),
            arrayOf("--list", "--organization-id", "a", "--organization-id", "b"),
        ).forEach { args ->
            assertFailsWith<IllegalArgumentException> { TrustListAdminArguments.parse(args) }
        }
    }
}
