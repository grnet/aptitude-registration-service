package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.code.CodeValidationService
import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.application.organization.OrganizationRepository
import com.example.wrpregistration.application.representative.RepresentativeIdentityProvider
import com.example.wrpregistration.application.representative.RepresentativeRepository
import com.example.wrpregistration.infrastructure.identity.KeycloakAdminAccessTokenProvider
import com.example.wrpregistration.infrastructure.identity.KeycloakAdminProperties
import com.example.wrpregistration.infrastructure.identity.KeycloakRepresentativeIdentityProvider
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
        representativeIdentityProvider:
            RepresentativeIdentityProvider,
        organizationRepository: OrganizationRepository,
    ): CodeValidationService =
        CodeValidationService(
            validationCodeRepository = validationCodeRepository,
            representativeRepository = representativeRepository,
            representativeIdentityProvider =
                representativeIdentityProvider,
            organizationRepository = organizationRepository,
        )
}
