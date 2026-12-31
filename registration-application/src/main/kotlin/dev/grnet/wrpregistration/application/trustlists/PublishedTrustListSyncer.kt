package dev.grnet.wrpregistration.application.trustlists

import java.time.Clock
import java.util.Collections

class PublishedTrustListSyncer(
    private val source: PublishedTrustListSource,
    private val clock: Clock,
    private val publisher: PublishedTrustListPublisher,
) {
    // make a volatile variable to keep the latest snapshot already fetched
    @Volatile
    private var snapshot: PublishedTrustListSnapshot? = null

    fun latestSnapshot(): PublishedTrustListSnapshot? = snapshot

    @Synchronized
    fun sync(): PublishedTrustListSnapshot {
        val unique = linkedMapOf<String, MutableSet<java.net.URI>>()

        source.fetch().forEach { record ->
            require(record.canonicalJson.isNotBlank()) { "Empty entity payload" }
            require(record.sources.isNotEmpty()) { "Missing entity provenance" }
            unique.getOrPut(record.canonicalJson) { linkedSetOf() }.addAll(record.sources)
        }

        val records =
            unique.map { (json, sources) ->
                PublishedTrustListRecord(
                    canonicalJson = json,
                    sources = Collections.unmodifiableSet(LinkedHashSet(sources)),
                )
            }

        val completed =
            PublishedTrustListSnapshot(
                collectedAt = clock.instant(),
                records = Collections.unmodifiableList(records),
            )

        publisher.publish(completed)
        snapshot = completed
        return completed
    }
}
