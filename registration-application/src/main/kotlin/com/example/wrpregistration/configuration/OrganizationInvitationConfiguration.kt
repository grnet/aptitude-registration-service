package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.code.ValidationCodeDelivery
import com.example.wrpregistration.application.code.ValidationCodeGenerator
import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.application.invitation.OrganizationInvitationService
import com.example.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class OrganizationInvitationConfiguration {

    @Bean
    fun organizationInvitationService(
        representativeRepository: RepresentativeRepository,
        validationCodeGenerator: ValidationCodeGenerator,
        validationCodeRepository: ValidationCodeRepository,
        validationCodeDelivery: ValidationCodeDelivery,
    ): OrganizationInvitationService =
        OrganizationInvitationService(
            representativeRepository = representativeRepository,
            validationCodeGenerator = validationCodeGenerator,
            validationCodeRepository = validationCodeRepository,
            validationCodeDelivery = validationCodeDelivery,
        )
}
