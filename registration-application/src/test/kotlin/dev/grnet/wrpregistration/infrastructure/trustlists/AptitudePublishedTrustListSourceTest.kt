package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListPublisher
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSyncer
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AptitudePublishedTrustListSourceTest {
    private val lotl = URI("https://example.test/lotl.json")
    private val mapper = JsonMapper.builder().build()
    private val entity = """{"TrustedEntityInformation":{"TEName":[{"value":"A"}]},"TrustedEntityServices":[]}"""

    private fun index(vararg locations: String): String {
        val pointers = locations.joinToString(",") { """{"LoTELocation":"$it"}""" }
        return """{"LoTE":{"ListAndSchemeInformation":{"PointersToOtherLoTE":[$pointers]}}}"""
    }

    @Test
    fun `discovers every list and deduplicates identical entities without domains`() {
        val locations = (1..5).map { "https://example.test/$it.json" }
        val requested = mutableListOf<URI>()
        val source =
            AptitudePublishedTrustListSource(
                TrustListJsonClient { uri ->
                    requested.add(uri)
                    if (uri == lotl) {
                        index(*locations.toTypedArray())
                    } else {
                        """{"LoTE":{"TrustedEntitiesList":[$entity]}}"""
                    }
                },
                mapper,
                lotl,
            )
        val snapshot = PublishedTrustListSyncer(source, Clock.systemUTC(), PublishedTrustListPublisher {}).sync()
        assertEquals(6, requested.size)
        assertEquals(1, snapshot.records.size)
        assertEquals(locations.map(::URI).toSet(), snapshot.records.single().sources)
    }

    @Test
    fun `off origin pointer is rejected before fetching any child`() {
        val requests = mutableListOf<URI>()
        val source =
            AptitudePublishedTrustListSource(
                TrustListJsonClient { uri ->
                    requests.add(uri)
                    index("https://foreign.test/list.json")
                },
                mapper,
                lotl,
            )
        assertFailsWith<IllegalArgumentException> { source.fetch() }
        assertEquals(listOf(lotl), requests)
    }

    @Test
    fun `one failed list fails the entire collection`() {
        val source =
            AptitudePublishedTrustListSource(
                TrustListJsonClient { uri ->
                    when (uri.path) {
                        "/lotl.json" -> index("https://example.test/a.json", "https://example.test/b.json")
                        "/a.json" -> """{"LoTE":{"TrustedEntitiesList":[$entity]}}"""
                        else -> error("Unavailable list")
                    }
                },
                mapper,
                lotl,
            )
        assertFailsWith<IllegalStateException> { source.fetch() }
    }

    @Test
    fun `metadata only published list contributes no entries and other lists are collected`() {
        val requested = mutableListOf<URI>()
        val source =
            AptitudePublishedTrustListSource(
                TrustListJsonClient { uri ->
                    requested.add(uri)
                    when (uri.path) {
                        "/lotl.json" -> index("https://example.test/empty.json", "https://example.test/populated.json")
                        "/empty.json" ->
                            """{"LoTE":{"ListAndSchemeInformation":{"LoTEType":"http://uri.etsi.org/19602/LoTEType/EUPubEAAProvidersList"}}}"""
                        else -> """{"LoTE":{"TrustedEntitiesList":[$entity]}}"""
                    }
                },
                mapper,
                lotl,
            )
        val records = source.fetch()
        assertEquals(3, requested.size)
        assertEquals(1, records.size)
        assertEquals(setOf(URI("https://example.test/populated.json")), records.single().sources)
    }

    @Test
    fun `explicit empty entity array is accepted`() {
        assertTrue(sourceReturning("""{"LoTE":{"TrustedEntitiesList":[]}}""").fetch().isEmpty())
    }

    @Test
    fun `missing entities without valid metadata is rejected`() {
        listOf(
            "{}",
            """{"LoTE":{}}""",
            """{"LoTE":{"ListAndSchemeInformation":{}}}""",
            """{"LoTE":{"ListAndSchemeInformation":{"LoTEType":""}}}""",
        ).forEach { document ->
            assertFailsWith<IllegalArgumentException> { sourceReturning(document).fetch() }
        }
    }

    @Test
    fun `null and malformed entity fields are not treated as empty lists`() {
        listOf("null", "{}", "42", "\"invalid\"").forEach { entities ->
            val document =
                """{"LoTE":{"ListAndSchemeInformation":{"LoTEType":"EAA"},"TrustedEntitiesList":$entities}}"""
            assertFailsWith<IllegalArgumentException> { sourceReturning(document).fetch() }
        }
    }

    private fun sourceReturning(document: String): AptitudePublishedTrustListSource =
        AptitudePublishedTrustListSource(
            TrustListJsonClient { uri ->
                if (uri == lotl) index("https://example.test/list.json") else document
            },
            mapper,
            lotl,
        )
}
