package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRegistrationService
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.application.representative.RepresentativeUpdateService
import dev.grnet.wrpregistration.infrastructure.notification.MailValidationCodeDelivery
import dev.grnet.wrpregistration.infrastructure.security.SecureValidationCodeGenerator
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSender

@ConfigurationProperties("wrp.registration-mail")
data class RegistrationMailProperties(
    val fromAddress: String,
) {
    init {
        require(fromAddress.isNotBlank()) {
            "Registration mail sender address must not be blank"
        }
    }
}

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RegistrationMailProperties::class)
class RepresentativeRegistrationConfiguration {
    @Bean
    fun validationCodeGenerator(): ValidationCodeGenerator = SecureValidationCodeGenerator()

    @Bean
    fun validationCodeDelivery(
        mailSender: JavaMailSender,
        properties: RegistrationMailProperties,
    ): ValidationCodeDelivery =
        MailValidationCodeDelivery(
            mailSender = mailSender,
            fromAddress = properties.fromAddress,
        )

    @Bean
    fun representativeRegistrationService(
        representativeRepository: RepresentativeRepository,
        representativeIdentityProvider: RepresentativeIdentityProvider,
        validationCodeGenerator: ValidationCodeGenerator,
        validationCodeRepository: ValidationCodeRepository,
        validationCodeDelivery: ValidationCodeDelivery,
        organizationResolver: ObjectProvider<RegistrationOrganizationResolver>,
    ): RepresentativeRegistrationService =
        RepresentativeRegistrationService(
            representativeRepository = representativeRepository,
            representativeIdentityProvider =
            representativeIdentityProvider,
            validationCodeGenerator = validationCodeGenerator,
            validationCodeRepository = validationCodeRepository,
            validationCodeDelivery = validationCodeDelivery,
            organizationResolver = organizationResolver.getIfAvailable(),
        )

    @Bean
    fun representativeUpdateService(
        representativeRepository: RepresentativeRepository,
        representativeIdentityProvider: RepresentativeIdentityProvider,
        validationCodeGenerator: ValidationCodeGenerator,
        validationCodeRepository: ValidationCodeRepository,
        validationCodeDelivery: ValidationCodeDelivery,
    ): RepresentativeUpdateService =
        RepresentativeUpdateService(
            representativeRepository = representativeRepository,
            representativeIdentityProvider =
            representativeIdentityProvider,
            validationCodeGenerator = validationCodeGenerator,
            validationCodeRepository = validationCodeRepository,
            validationCodeDelivery = validationCodeDelivery,
        )
}
