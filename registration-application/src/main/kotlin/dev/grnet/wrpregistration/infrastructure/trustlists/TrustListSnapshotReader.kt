package dev.grnet.wrpregistration.infrastructure.trustlists

import tools.jackson.databind.json.JsonMapper
import java.io.InputStream

class TrustListSnapshotReader(
    private val mapper: JsonMapper,
) {
    /** Reads non-blank TEName values from every LoTE trusted entity. */
    fun readNames(input: InputStream): List<Set<String>> {
        val entities = mapper.readTree(input).path("LoTE").path("TrustedEntitiesList")
        require(entities.isArray) { "Expected LoTE.TrustedEntitiesList array" }
        return entities
            .iterator()
            .asSequence()
            .map { entity ->
                val names = entity.path("TrustedEntityInformation").path("TEName")
                require(names.isArray) { "Expected TEName array" }
                names
                    .iterator()
                    .asSequence()
                    .mapNotNull { it.path("value").stringValue()?.takeIf(String::isNotBlank) }
                    .toSet()
                    .also { require(it.isNotEmpty()) { "Trust-list entity has no name" } }
            }.toList()
    }
}
