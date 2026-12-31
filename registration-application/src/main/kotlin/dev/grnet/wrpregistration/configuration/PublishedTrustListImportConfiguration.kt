package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListImportService
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListOrganizationResolver
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListPublisher
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRepository
import dev.grnet.wrpregistration.infrastructure.trustlists.AptitudeOrganizationResolver
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.json.JsonMapper

@Configuration(proxyBeanMethods = false)
class PublishedTrustListImportConfiguration {
    @Bean
    fun publishedTrustListOrganizationResolver(mapper: JsonMapper): PublishedTrustListOrganizationResolver =
        AptitudeOrganizationResolver(mapper)

    @Bean
    fun publishedTrustListPublisher(
        resolver: PublishedTrustListOrganizationResolver,
        repository: PublishedTrustListRepository,
        journal: EventJournal,
    ): PublishedTrustListPublisher = PublishedTrustListImportService(resolver, repository, journal)
}
