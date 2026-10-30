package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.registration.RegistrationApplicationRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationService
import com.example.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class RegistrationApplicationConfiguration {
    @Bean
    fun registrationApplicationService(
        applicationRepository: RegistrationApplicationRepository,
        representativeRepository: RepresentativeRepository,
    ): RegistrationApplicationService =
        RegistrationApplicationService(
            applicationRepository = applicationRepository,
            representativeRepository = representativeRepository,
        )
}