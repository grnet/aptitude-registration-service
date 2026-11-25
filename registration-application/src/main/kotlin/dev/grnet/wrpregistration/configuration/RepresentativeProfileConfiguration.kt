package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.application.organization.OrganizationRepository
import dev.grnet.wrpregistration.application.profile.RepresentativeProfileService
import dev.grnet.wrpregistration.application.profile.TrustListCatalog
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.beans.factory.ObjectProvider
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
        controlledRecordQueryRepository: ControlledRegistrationRecordQueryRepository,
        trustListCatalog: ObjectProvider<TrustListCatalog>,
    ): RepresentativeProfileService =
        RepresentativeProfileService(
            representativeRepository = representativeRepository,
            validationCodeRepository = validationCodeRepository,
            organizationRepository = organizationRepository,
            applicationQueryRepository = applicationQueryRepository,
            controlledRecordQueryRepository = controlledRecordQueryRepository,
            trustListCatalog = trustListCatalog.getIfAvailable { TrustListCatalog { emptyList() } },
        )
}
