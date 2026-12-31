package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.organization.OrganizationAdminRepository
import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration(proxyBeanMethods = false)
class OrganizationAdminConfiguration {
    @Bean
    fun organizationAdminService(
        repository: OrganizationAdminRepository,
        journal: EventJournal,
        clock: Clock,
    ): OrganizationAdminService = OrganizationAdminService(repository, journal, clock)
}
