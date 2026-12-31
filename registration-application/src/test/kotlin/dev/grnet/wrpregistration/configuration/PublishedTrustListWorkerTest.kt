package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListPublisher
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSource
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSyncer
import org.junit.jupiter.api.Test
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PublishedTrustListWorkerTest {
    @Test
    fun `failed cycle can be followed by successful cycle`() {
        var calls = 0
        val syncer =
            PublishedTrustListSyncer(
                PublishedTrustListSource {
                    calls++
                    check(calls > 1) { "Temporary failure" }
                    emptyList()
                },
                Clock.systemUTC(),
                PublishedTrustListPublisher {},
            )
        val worker = PublishedTrustListWorker(syncer)
        worker.collect()
        assertNull(syncer.latestSnapshot())
        worker.collect()
        assertNotNull(syncer.latestSnapshot())
        assertEquals(2, calls)
    }
}
