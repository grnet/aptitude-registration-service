@file:Suppress("ktlint:standard:no-wildcard-imports")

package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.notification.NotificationDelivery
import dev.grnet.wrpregistration.application.notification.NotificationDeliveryService
import dev.grnet.wrpregistration.application.notification.NotificationOutbox
import dev.grnet.wrpregistration.infrastructure.notification.MailNotificationDelivery
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import java.time.Clock
import java.time.Duration

@Configuration(proxyBeanMethods = false)
class NotificationConfiguration {
    @Bean fun registrationClock(): Clock = Clock.systemUTC()

    @Bean fun notificationDelivery(
        sender: JavaMailSender,
        properties: RegistrationMailProperties,
    ): NotificationDelivery = MailNotificationDelivery(sender, properties.fromAddress)

    @Bean fun notificationDeliveryService(
        outbox: NotificationOutbox,
        delivery: NotificationDelivery,
        clock: Clock,
        @Value("\${wrp.notification.lease:PT5M}") lease: Duration,
        @Value("\${wrp.notification.batch-size:1}") batch: Int,
        @Value("\${wrp.notification.maximum-attempts:8}") attempts: Int,
    ) = NotificationDeliveryService(outbox, delivery, clock, lease, batch, attempts)
}

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = ["wrp.notification.enabled"], havingValue = "true")
class NotificationWorkerConfiguration(
    private val service: NotificationDeliveryService,
) {
    @Scheduled(fixedDelayString = "\${wrp.notification.poll-ms:1000}")
    fun deliver() = service.deliverBatch()
}
