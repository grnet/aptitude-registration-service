package dev.grnet.wrpregistration.application.trustlists

import java.net.URI
import java.time.Instant

data class PublishedTrustListRecord(
    val canonicalJson: String,
    val sources: Set<URI>,
)

data class PublishedTrustListSnapshot(
    val collectedAt: Instant,
    val records: List<PublishedTrustListRecord>,
)

fun interface PublishedTrustListSource {
    fun fetch(): List<PublishedTrustListRecord>
}
