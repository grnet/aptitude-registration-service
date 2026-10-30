package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.registration.PublishedRegistrationRecordRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationService
import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class RegistrationApplicationConfiguration {
    @Bean
    fun registrationApplicationService(
        applicationRepository: RegistrationApplicationRepository,
        registrationApplicationQueryRepository: RegistrationApplicationQueryRepository,
        representativeRepository: RepresentativeRepository,
        publishedRegistrationRecordRepository: PublishedRegistrationRecordRepository,
    ): RegistrationApplicationService =
        RegistrationApplicationService(
            applicationRepository = applicationRepository,
            applicationQueryRepository = registrationApplicationQueryRepository,
            representativeRepository = representativeRepository,
            publishedRegistrationRecordRepository = publishedRegistrationRecordRepository,
        )
}