package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.application.organization.OrganizationRepository
import com.example.wrpregistration.application.profile.RepresentativeProfileService
import com.example.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import com.example.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import com.example.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class RepresentativeProfileConfiguration {

    @Bean
    fun representativeProfileService(
        representativeRepository: RepresentativeRepository,
        validationCodeRepository: ValidationCodeRepository,
        organizationRepository: OrganizationRepository,
        applicationQueryRepository: RegistrationApplicationQueryRepository,
        controlledRecordQueryRepository:
            ControlledRegistrationRecordQueryRepository,
    ): RepresentativeProfileService =
        RepresentativeProfileService(
            representativeRepository = representativeRepository,
            validationCodeRepository = validationCodeRepository,
            organizationRepository = organizationRepository,
            applicationQueryRepository = applicationQueryRepository,
            controlledRecordQueryRepository = controlledRecordQueryRepository,
        )
}
