package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.profile.RepresentativeProfileService
import dev.grnet.wrpregistration.application.profile.TrustListCatalog
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentitySynchronizer
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import dev.grnet.wrpregistration.presentation.representative.RepresentativeIdentitySyncInterceptor
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration(proxyBeanMethods = false)
class RepresentativeProfileConfiguration {
    @Bean
    fun representativeProfileService(
        representativeRepository: RepresentativeRepository,
        organizationRepository: OrganizationRepository,
        applicationQueryRepository: RegistrationApplicationQueryRepository,
        controlledRecordQueryRepository: ControlledRegistrationRecordQueryRepository,
        trustListCatalog: ObjectProvider<TrustListCatalog>,
    ): RepresentativeProfileService =
        RepresentativeProfileService(
            representativeRepository = representativeRepository,
            organizationRepository = organizationRepository,
            applicationQueryRepository = applicationQueryRepository,
            controlledRecordQueryRepository = controlledRecordQueryRepository,
            trustListCatalog = trustListCatalog.getIfAvailable { TrustListCatalog { emptyList() } },
        )

    @Bean
    fun representativeIdentitySynchronizer(representativeRepository: RepresentativeRepository): RepresentativeIdentitySynchronizer =
        RepresentativeIdentitySynchronizer(representativeRepository)

    /** Synchronizes the caller's name and email from the access token before every API request. */
    @Bean
    fun representativeIdentitySyncWebConfigurer(synchronizer: RepresentativeIdentitySynchronizer): WebMvcConfigurer =
        object : WebMvcConfigurer {
            override fun addInterceptors(registry: InterceptorRegistry) {
                registry
                    .addInterceptor(RepresentativeIdentitySyncInterceptor(synchronizer))
                    .addPathPatterns("/api/v1/**")
            }
        }
}
