package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRecord
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSource
import org.erdtman.jcs.JsonCanonicalizer
import tools.jackson.databind.json.JsonMapper
import java.net.URI

class AptitudePublishedTrustListSource(
    private val client: TrustListJsonClient,
    private val mapper: JsonMapper,
    private val lotl: URI,
) : PublishedTrustListSource {
    init {
        require(lotl.scheme == "https" && lotl.host != null)
        require(lotl.userInfo == null && lotl.fragment == null)
    }

    override fun fetch(): List<PublishedTrustListRecord> {
        val pointers =
            mapper
                .readTree(client.get(lotl))
                .path("LoTE")
                .path("ListAndSchemeInformation")
                .path("PointersToOtherLoTE")
        require(pointers.isArray && pointers.size() > 0) { "Missing LoTL pointers" }
        val locations =
            pointers
                .values()
                .map { pointer ->
                    val value = pointer.path("LoTELocation").stringValue()
                    require(!value.isNullOrBlank()) { "Missing LoTELocation" }
                    URI(value).also { uri ->
                        require(
                            uri.scheme == "https" &&
                                uri.host == lotl.host &&
                                effectivePort(uri) == effectivePort(lotl) &&
                                uri.userInfo == null &&
                                uri.fragment == null,
                        ) { "Unapproved trust-list location" }
                    }
                }.toSet()
        return locations.flatMap { location ->
            val list =
                mapper
                    .readTree(client.get(location))
                    .path("LoTE")
            require(list.isObject) { "Missing LoTE object in $location" }
            val entities = list.path("TrustedEntitiesList")
            if (entities.isMissingNode) {
                val metadata = list.path("ListAndSchemeInformation")
                val listType = metadata.path("LoTEType")
                require(metadata.isObject && listType.isString && !listType.stringValue().isNullOrBlank()) {
                    "Missing TrustedEntitiesList and list metadata in $location"
                }
                return@flatMap emptyList()
            }
            require(entities.isArray) { "Expected TrustedEntitiesList array in $location" }
            entities.values().map { entity ->
                require(entity.isObject) { "Expected entity object" }
                val information = entity.path("TrustedEntityInformation")
                require(information.isObject) { "Missing TrustedEntityInformation" }
                val names = information.path("TEName")
                require(names.isArray && names.any { !it.path("value").stringValue().isNullOrBlank() }) {
                    "Entity has no name"
                }
                PublishedTrustListRecord(
                    canonicalJson = JsonCanonicalizer(mapper.writeValueAsString(entity)).encodedString,
                    sources = setOf(location),
                )
            }
        }
    }

    private fun effectivePort(uri: URI): Int = if (uri.port == -1) 443 else uri.port
}
