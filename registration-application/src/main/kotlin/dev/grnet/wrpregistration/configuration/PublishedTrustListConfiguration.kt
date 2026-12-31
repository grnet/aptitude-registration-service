package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListPublisher
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSource
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSyncer
import dev.grnet.wrpregistration.infrastructure.trustlists.AptitudePublishedTrustListSource
import dev.grnet.wrpregistration.infrastructure.trustlists.HTTPTrustListJsonClient
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.Clock
import java.time.Duration

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnExpression("\${wrp.trust-lists.enabled:\${TRUST_LISTS_ENABLED:false}}")
class PublishedTrustListConfiguration {
    @Bean
    fun publishedTrustListSource(
        mapper: JsonMapper,
        @Value("\${wrp.trust-lists.lotl-uri:\${TRUST_LISTS_LOTL_URI:}}") lotlUri: URI,
        @Value("\${wrp.trust-lists.timeout:\${TRUST_LISTS_TIMEOUT:PT10S}}") timeout: Duration,
        @Value("\${wrp.trust-lists.max-response-bytes:\${TRUST_LISTS_MAX_RESPONSE_BYTES:5242880}}") maxBytes: Int,
    ): PublishedTrustListSource =
        AptitudePublishedTrustListSource(
            client = HTTPTrustListJsonClient(timeout, maxBytes),
            mapper = mapper,
            lotl = lotlUri,
        )

    @Bean
    fun publishedTrustListSyncer(
        source: PublishedTrustListSource,
        clock: Clock,
        publisher: PublishedTrustListPublisher,
    ): PublishedTrustListSyncer = PublishedTrustListSyncer(source, clock, publisher)

    @Bean
    @ConditionalOnExpression("\${wrp.trust-lists.polling-enabled:true}")
    fun publishedTrustListWorker(syncer: PublishedTrustListSyncer): PublishedTrustListWorker = PublishedTrustListWorker(syncer)
}

class PublishedTrustListWorker(
    private val syncer: PublishedTrustListSyncer,
) {
    private val log = LoggerFactory.getLogger(PublishedTrustListWorker::class.java)

    @Scheduled(
        fixedDelayString = "\${wrp.trust-lists.poll:\${TRUST_LISTS_POLL:PT30S}}",
        initialDelayString = "\${wrp.trust-lists.poll:\${TRUST_LISTS_POLL:PT30S}}",
    )
    fun collect() {
        try {
            val result = syncer.sync()
            log.info("Collected {} unique trust-list entries", result.records.size)
        } catch (exception: RuntimeException) {
            log.warn("Trust-list collection failed ({})", exception.javaClass.simpleName)
        }
    }
}
