package dev.grnet.wrpregistration.infrastructure.persistence.organization

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Puts one listed demo Organization, with the email domain
 * [DEMO_DOMAIN], into the database when the application starts with the
 * `demo` profile.
 *
 * Without it the Organization domain catalog is empty, so
 * [JdbcRegistrationOrganizationResolver] rejects every registration with
 * `422` until someone inserts data by hand.
 *
 * Running it again changes nothing: an existing demo Organization is kept
 * (and listed again), and an existing owner of the domain is kept.
 */
@Component
@Profile("demo")
class DemoOrganizationSeeder(
    private val jdbc: JdbcClient,
) : ApplicationRunner {
    @Transactional
    override fun run(args: ApplicationArguments) {
        jdbc
            .sql(
                """
                INSERT INTO organizations (organization_id, name, listed)
                VALUES (:organizationId, :name, true)
                ON CONFLICT (organization_id) DO UPDATE SET listed = true
                """.trimIndent(),
            ).param("organizationId", DEMO_ORGANIZATION_ID)
            .param("name", DEMO_ORGANIZATION_NAME)
            .update()

        jdbc
            .sql(
                """
                INSERT INTO organization_domains (domain, organization)
                SELECT :domain, id FROM organizations
                WHERE organization_id = :organizationId
                ON CONFLICT (domain) DO NOTHING
                """.trimIndent(),
            ).param("domain", DEMO_DOMAIN)
            .param("organizationId", DEMO_ORGANIZATION_ID)
            .update()

        logger.info(
            "Demo profile: Organization {} accepts registrations from @{}",
            DEMO_ORGANIZATION_ID,
            DEMO_DOMAIN,
        )
    }

    companion object {
        const val DEMO_ORGANIZATION_ID = "org-grnet-demo"
        const val DEMO_ORGANIZATION_NAME = "GRNET (demo)"
        const val DEMO_DOMAIN = "grnet.gr"

        private val logger = LoggerFactory.getLogger(DemoOrganizationSeeder::class.java)
    }
}
