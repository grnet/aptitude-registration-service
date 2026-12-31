package dev.grnet.wrpregistration.application.trustlists

import org.junit.jupiter.api.Test
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class PublishedTrustListSyncerTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `duplicates merge provenance and distinct content remains`() {
        val a = URI("https://example.test/a.json")
        val b = URI("https://example.test/b.json")
        val syncer =
            PublishedTrustListSyncer(
                PublishedTrustListSource {
                    listOf(
                        PublishedTrustListRecord("{\"name\":\"A\"}", setOf(a)),
                        PublishedTrustListRecord("{\"name\":\"A\"}", setOf(b)),
                        PublishedTrustListRecord("{\"name\":\"A\",\"service\":2}", setOf(a)),
                    )
                },
                clock,
                PublishedTrustListPublisher {},
            )
        assertNull(syncer.latestSnapshot())
        val snapshot = syncer.sync()
        assertEquals(2, snapshot.records.size)
        assertEquals(setOf(a, b), snapshot.records.first().sources)
        assertEquals(clock.instant(), snapshot.collectedAt)
        assertSame(snapshot, syncer.latestSnapshot())
    }

    @Test
    fun `failure preserves previous successful snapshot`() {
        var fail = false
        val syncer =
            PublishedTrustListSyncer(
                PublishedTrustListSource {
                    check(!fail) { "Network failure" }
                    emptyList()
                },
                clock,
                PublishedTrustListPublisher {},
            )
        val previous = syncer.sync()
        fail = true
        assertFailsWith<IllegalStateException> { syncer.sync() }
        assertSame(previous, syncer.latestSnapshot())
    }

    @Test
    fun `invalid record does not publish snapshot`() {
        val syncer =
            PublishedTrustListSyncer(
                PublishedTrustListSource { listOf(PublishedTrustListRecord("", emptySet())) },
                clock,
                PublishedTrustListPublisher {},
            )
        assertFailsWith<IllegalArgumentException> { syncer.sync() }
        assertNull(syncer.latestSnapshot())
    }

    @Test
    fun `persistence failure does not replace the last successful snapshot`() {
        var fail = false
        val syncer =
            PublishedTrustListSyncer(
                PublishedTrustListSource { emptyList() },
                clock,
                PublishedTrustListPublisher { check(!fail) { "Database failure" } },
            )
        val previous = syncer.sync()
        fail = true
        assertFailsWith<IllegalStateException> { syncer.sync() }
        assertSame(previous, syncer.latestSnapshot())
    }
}
