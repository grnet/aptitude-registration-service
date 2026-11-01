package com.example.wrpregistration.configuration

import com.example.wrpregistration.application.record.ControlledRegistrationRecordQueryRepository
import com.example.wrpregistration.application.record.ControlledRegistrationRecordService
import com.example.wrpregistration.application.representative.RepresentativeRepository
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