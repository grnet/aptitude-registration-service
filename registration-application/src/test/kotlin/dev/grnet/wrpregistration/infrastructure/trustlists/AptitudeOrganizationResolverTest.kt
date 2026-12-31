package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRecord
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class AptitudeOrganizationResolverTest {
    private val mapper = JsonMapper.builder().build()
    private val resolver = AptitudeOrganizationResolver(mapper)

    @Test
    fun `website identity survives name and service changes without creating email domains`() {
        val before = resolver.resolve(record("GRNET", listOf("https://GRNET.gr:443")))
        val after = resolver.resolve(record("GRNET S.A.", listOf("https://grnet.gr/")))
        assertEquals(before.sourceKey, after.sourceKey)
        assertEquals("GRNET S.A.", after.name)
        assertEquals(URI("https://grnet.gr/"), after.website)
    }

    @Test
    fun `identity preserves full URI and source namespace`() {
        val root = resolver.resolve(record("A", listOf("https://example.org/")))
        val path = resolver.resolve(record("A", listOf("https://example.org/provider")))
        val query = resolver.resolve(record("A", listOf("https://example.org/?provider=A")))
        val otherOrigin = resolver.resolve(record("A", listOf("https://example.org/"), "https://other.test/list.json"))
        assertNotEquals(root.sourceKey, path.sourceKey)
        assertNotEquals(root.sourceKey, query.sourceKey)
        assertNotEquals(root.sourceKey, otherOrigin.sourceKey)
    }

    @Test
    fun `rejects missing ambiguous or credential bearing websites`() {
        listOf(
            emptyList(),
            listOf("mailto:contact@example.org"),
            listOf("https://one.example/", "https://two.example/"),
            listOf("https://user:password@example.org/"),
            listOf("https://example.org/#fragment"),
        ).forEach { addresses ->
            assertFailsWith<IllegalArgumentException> { resolver.resolve(record("A", addresses)) }
        }
    }

    @Test
    fun `repeated equivalent website addresses are one identity`() {
        val organization = resolver.resolve(record("A", listOf("https://example.org", "https://EXAMPLE.org:443/")))
        assertEquals(URI("https://example.org/"), organization.website)
    }

    @Test
    fun `extracts optional postal address and normalizes its values`() {
        val organization = resolver.resolve(record("GRNET S.A.", listOf("https://grnet.gr/"), postalAddress = true))
        assertEquals("GRNET S.A.", organization.legalName)
        assertEquals("7, Kifisias Av.", organization.postalAddress?.street)
        assertEquals("Athens", organization.postalAddress?.city)
        assertEquals("11523", organization.postalAddress?.postalCode)
        assertEquals("EL", organization.postalAddress?.country)
    }

    @Test
    fun `rejects conflicting postal addresses`() {
        assertFailsWith<IllegalArgumentException> {
            resolver.resolve(record("A", listOf("https://example.org/"), postalAddress = true, secondPostalAddress = true))
        }
    }

    private fun record(
        name: String,
        addresses: List<String>,
        source: String = "https://source.test/list.json",
        postalAddress: Boolean = false,
        secondPostalAddress: Boolean = false,
    ): PublishedTrustListRecord {
        val postalAddresses =
            buildList {
                if (postalAddress) {
                    add(
                        mapOf(
                            "StreetAddress" to " 7, Kifisias Av. ",
                            "Locality" to " Athens ",
                            "PostalCode" to "11523",
                            "Country" to "el",
                        ),
                    )
                }
                if (secondPostalAddress) {
                    add(mapOf("StreetAddress" to "Other", "Country" to "EL"))
                }
            }
        return PublishedTrustListRecord(
            mapper.writeValueAsString(
                mapOf(
                    "TrustedEntityInformation" to
                        mapOf(
                            "TEName" to listOf(mapOf("lang" to "en", "value" to name)),
                            "TEAddress" to
                                mapOf(
                                    "TEElectronicAddress" to addresses.map { mapOf("uriValue" to it) },
                                    "TEPostalAddress" to postalAddresses,
                                ),
                        ),
                ),
            ),
            setOf(URI(source)),
        )
    }
}
