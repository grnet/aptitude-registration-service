package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.code.ValidationCodeDelivery
import com.example.wrpregistration.application.code.ValidationCodeGenerator
import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.application.representative.RepresentativeIdentityProvider
import com.example.wrpregistration.application.representative.RepresentativeRegistrationService
import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.application.representative.RepresentativeUpdateService
import com.example.wrpregistration.infrastructure.notification.MailValidationCodeDelivery
import com.example.wrpregistration.infrastructure.security.SecureValidationCodeGenerator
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
    fun validationCodeGenerator(): ValidationCodeGenerator =
        SecureValidationCodeGenerator()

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
        representativeIdentityProvider:
            RepresentativeIdentityProvider,
        validationCodeGenerator: ValidationCodeGenerator,
        validationCodeRepository: ValidationCodeRepository,
        validationCodeDelivery: ValidationCodeDelivery,
    ): RepresentativeRegistrationService =
        RepresentativeRegistrationService(
            representativeRepository = representativeRepository,
            representativeIdentityProvider =
                representativeIdentityProvider,
            validationCodeGenerator = validationCodeGenerator,
            validationCodeRepository = validationCodeRepository,
            validationCodeDelivery = validationCodeDelivery,
        )

    @Bean
    fun representativeUpdateService(
        representativeRepository: RepresentativeRepository,
        representativeIdentityProvider:
            RepresentativeIdentityProvider,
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
