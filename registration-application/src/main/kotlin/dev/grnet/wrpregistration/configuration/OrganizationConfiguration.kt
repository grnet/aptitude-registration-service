package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.organization.OrganizationService
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class OrganizationConfiguration {

    @Bean
    fun organizationService(
        organizationRepository: OrganizationRepository,
        representativeRepository: RepresentativeRepository,
    ) : OrganizationService = OrganizationService(organizationRepository, representativeRepository)
}