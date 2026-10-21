package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.organization.OrganizationRepository
import com.example.wrpregistration.application.organization.OrganizationService
import com.example.wrpregistration.application.representative.RepresentativeRepository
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