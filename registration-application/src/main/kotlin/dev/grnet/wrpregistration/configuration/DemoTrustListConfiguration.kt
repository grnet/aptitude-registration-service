package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.profile.TrustListCatalog
import dev.grnet.wrpregistration.application.profile.TrustListEntry
import dev.grnet.wrpregistration.application.profile.TrustListKind
import dev.grnet.wrpregistration.infrastructure.trustlists.TrustListSnapshotReader
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

@ConfigurationProperties("wrp.demo.trustlist")
data class DemoTrustListProperties(
    val enabled: Boolean = false,
    val snapshots: List<Snapshot>,
) {
    data class Snapshot(
        val path: String,
        val source: URI,
        val entries: List<Binding>,
    )

    data class Binding(
        val name: String,
        val organizationId: String,
        val kind: TrustListKind,
    )
}

@Configuration(proxyBeanMethods = false)
@Profile("demo")
@ConditionalOnProperty(
    prefix = "wrp.demo.trustlist",
    name = ["enabled"],
    havingValue = "true",
)
@EnableConfigurationProperties(DemoTrustListProperties::class)
class DemoTrustListConfiguration {
    @Bean
    fun trustListCatalog(
        properties: DemoTrustListProperties,
        mapper: JsonMapper,
        organizations: OrganizationRepository,
        organizationList: ObjectProvider<OrganizationListInitializer>,
    ): TrustListCatalog {
        // Load the Organization list first: the bindings below check that
        // their Organizations exist.
        organizationList.ifAvailable { }
        require(properties.snapshots.isNotEmpty()) { "Configure at least a single snapshot" }
        val reader = TrustListSnapshotReader(mapper)
        val mapped =
            properties.snapshots.flatMap { snapshot ->
                val source = snapshot.source
                require(source.scheme == "https" && source.port == -1 && source.userInfo == null) {
                    "Expected an HTTPS source without credentials"
                }
                require(snapshot.entries.isNotEmpty()) { "Configure trust-list entity bindings" }
                val names = Files.newInputStream(Path.of(snapshot.path)).use(reader::readNames)
                val assigned = mutableSetOf<Int>()
                snapshot.entries.map { binding ->
                    val matches = names.indices.filter { binding.name in names[it] }
                    require(matches.size == 1) { "Trust-list entity name must match exactly one entity" }
                    require(assigned.add(matches.single())) { "Duplicate trust-list entity binding" }
                    require(organizations.exists(binding.organizationId)) { "Unknown dashboard Organization" }
                    binding.organizationId to
                        TrustListEntry(
                            name = binding.name,
                            kind = binding.kind,
                            source = source.toString(),
                        )
                }
            }
        val byOrganization = mapped.distinct().groupBy({ it.first }, { it.second })
        return TrustListCatalog { byOrganization[it].orEmpty() }
    }
}
