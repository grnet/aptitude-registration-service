package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.invitation.OrganizationInvitationService
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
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
