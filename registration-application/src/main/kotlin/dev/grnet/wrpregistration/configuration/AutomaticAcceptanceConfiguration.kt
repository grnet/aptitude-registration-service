package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.audit.EventJournal
import dev.grnet.wrpregistration.application.registration.AutomaticApplicationAcceptance
import dev.grnet.wrpregistration.application.registration.EntityRegisterUpdater
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import java.time.Clock
import java.time.Duration

/**
 * Accepts pending applications automatically, in the background, until
 * the Entity Registrar tools exist. Enabled with
 * `wrp.auto-accept.enabled=true`.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = ["wrp.auto-accept.enabled"], havingValue = "true")
class AutomaticAcceptanceConfiguration {
    @Bean
    fun automaticApplicationAcceptance(
        applicationRepository: RegistrationApplicationRepository,
        entityRegisterUpdater: EntityRegisterUpdater,
        eventJournal: EventJournal,
        clock: Clock,
        @Value("\${wrp.auto-accept.after:PT5M}") acceptAfter: Duration,
    ): AutomaticApplicationAcceptance =
        AutomaticApplicationAcceptance(
            applicationRepository = applicationRepository,
            entityRegisterUpdater = entityRegisterUpdater,
            eventJournal = eventJournal,
            clock = clock,
            acceptAfter = acceptAfter,
        )

    @Bean
    fun automaticAcceptanceWorker(acceptance: AutomaticApplicationAcceptance): AutomaticAcceptanceWorker =
        AutomaticAcceptanceWorker(acceptance)
}

/**
 * Checks for due applications every `wrp.auto-accept.poll` on a scheduler
 * thread, so no request waits for it. Each application is accepted in its
 * own transaction: one failure does not block the others.
 */
class AutomaticAcceptanceWorker(
    private val acceptance: AutomaticApplicationAcceptance,
) {
    @Scheduled(
        fixedDelayString = "\${wrp.auto-accept.poll:PT30S}",
        initialDelayString = "\${wrp.auto-accept.poll:PT30S}",
    )
    fun acceptDueApplications() {
        acceptance.dueApplications().forEach { application ->
            try {
                if (acceptance.accept(application)) {
                    log.info("Accepted application {} automatically", application.id)
                }
            } catch (exception: RuntimeException) {
                log.warn("Could not accept application {} automatically", application.id, exception)
            }
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(AutomaticAcceptanceWorker::class.java)
    }
}
