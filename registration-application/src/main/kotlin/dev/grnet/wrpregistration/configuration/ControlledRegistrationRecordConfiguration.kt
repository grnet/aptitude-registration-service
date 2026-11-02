package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordService
import dev.grnet.wrpregistration.application.representative.RepresentativeRepository
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class ControlledRegistrationRecordConfiguration {

    @Bean
    fun controlledRegistrationRecordService(
        recordQueryRepository:
        ControlledRegistrationRecordQueryRepository,
        representativeRepository: RepresentativeRepository,
    ): ControlledRegistrationRecordService =
        ControlledRegistrationRecordService(
            recordQueryRepository = recordQueryRepository,
            representativeRepository = representativeRepository,
        )
}