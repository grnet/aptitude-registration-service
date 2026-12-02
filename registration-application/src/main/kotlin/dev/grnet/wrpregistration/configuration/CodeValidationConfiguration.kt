package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.code.CodeValidationService
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.infrastructure.identity.KeycloakAdminAccessTokenProvider
import dev.grnet.wrpregistration.infrastructure.identity.KeycloakAdminProperties
import dev.grnet.wrpregistration.infrastructure.identity.KeycloakRepresentativeIdentityProvider
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KeycloakAdminProperties::class)
class CodeValidationConfiguration {
    @Bean("keycloakAdminRestClient")
    fun keycloakAdminRestClient(
        builder: RestClient.Builder,
        properties: KeycloakAdminProperties,
    ): RestClient =
        builder
            .baseUrl(properties.serverUrl.toString())
            .build()

    @Bean
    fun keycloakAdminAccessTokenProvider(
        @Qualifier("keycloakAdminRestClient")
        restClient: RestClient,
        properties: KeycloakAdminProperties,
    ): KeycloakAdminAccessTokenProvider =
        KeycloakAdminAccessTokenProvider(
            restClient = restClient,
            properties = properties,
        )

    @Bean
    fun representativeIdentityProvider(
        @Qualifier("keycloakAdminRestClient")
        restClient: RestClient,
        properties: KeycloakAdminProperties,
        tokenProvider: KeycloakAdminAccessTokenProvider,
    ): RepresentativeIdentityProvider =
        KeycloakRepresentativeIdentityProvider(
            restClient = restClient,
            realm = properties.realm,
            accessTokenProvider = tokenProvider::getAccessToken,
        )

    @Bean
    fun codeValidationService(
        validationCodeRepository: ValidationCodeRepository,
        representativeRepository: RepresentativeRepository,
        representativeIdentityProvider: RepresentativeIdentityProvider,
        organizationRepository: OrganizationRepository,
        organizationResolver: RegistrationOrganizationResolver,
        eventJournal: EventJournal,
    ): CodeValidationService =
        CodeValidationService(
            validationCodeRepository = validationCodeRepository,
            representativeRepository = representativeRepository,
            representativeIdentityProvider =
            representativeIdentityProvider,
            organizationRepository = organizationRepository,
            organizationResolver = organizationResolver,
            eventJournal = eventJournal,
        )
}
