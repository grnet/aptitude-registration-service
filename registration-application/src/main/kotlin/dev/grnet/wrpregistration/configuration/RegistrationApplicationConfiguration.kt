package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.registration.PublishedRegistrationRecordRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationQueryRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationRepository
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationService
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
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
        eventJournal: EventJournal,
    ): RegistrationApplicationService =
        RegistrationApplicationService(
            applicationRepository = applicationRepository,
            applicationQueryRepository = registrationApplicationQueryRepository,
            representativeRepository = representativeRepository,
            publishedRegistrationRecordRepository = publishedRegistrationRecordRepository,
            eventJournal = eventJournal,
        )
}
