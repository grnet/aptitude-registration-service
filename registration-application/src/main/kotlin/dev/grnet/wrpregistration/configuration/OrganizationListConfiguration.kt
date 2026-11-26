package dev.grnet.wrpregistration.configuration

import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import dev.grnet.wrpregistration.application.organization.OrganizationListLoader
import dev.grnet.wrpregistration.application.organization.OrganizationListSource
import dev.grnet.wrpregistration.application.organization.OrganizationListWriter
import dev.grnet.wrpregistration.infrastructure.organizationlist.DemoOrganizationListSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.InitializingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * `wrp.organizations.source` chooses where the Organization list comes
 * from. Only `demo` exists for now; without a source nothing is loaded.
 */
@ConfigurationProperties("wrp.organizations")
data class OrganizationListProperties(
    val source: String? = null,
    val demo: List<DemoOrganization> = emptyList(),
) {
    data class DemoOrganization(
        val id: String,
        val name: String,
        val emailDomains: List<String>,
    )
}

/**
 * Loads the Organization list while the application context starts, not
 * after it, so that beans that check Organizations at startup (e.g. the
 * demo trust-list catalog) can wait for it.
 */
class OrganizationListInitializer(
    private val loader: OrganizationListLoader,
) : InitializingBean {
    override fun afterPropertiesSet() {
        logger.info("Loaded {} listed Organizations", loader.load())
    }

    private companion object {
        private val logger = LoggerFactory.getLogger(OrganizationListInitializer::class.java)
    }
}

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "wrp.organizations", name = ["source"])
@EnableConfigurationProperties(OrganizationListProperties::class)
class OrganizationListConfiguration {
    @Bean
    @ConditionalOnProperty(prefix = "wrp.organizations", name = ["source"], havingValue = "demo")
    fun demoOrganizationListSource(properties: OrganizationListProperties): OrganizationListSource =
        DemoOrganizationListSource(
            properties.demo.map { OrganizationImportRow(it.id, it.name, it.emailDomains) },
        )

    @Bean
    fun organizationListInitializer(
        source: OrganizationListSource,
        writer: OrganizationListWriter,
    ): OrganizationListInitializer = OrganizationListInitializer(OrganizationListLoader(source, writer))
}
