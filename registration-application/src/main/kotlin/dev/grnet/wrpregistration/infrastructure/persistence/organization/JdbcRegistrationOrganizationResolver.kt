package dev.grnet.wrpregistration.infrastructure.persistence.organization

import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationResolver
import dev.grnet.wrpregistration.application.representative.RegistrationOrganizationUnavailable
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.Locale
import java.util.UUID

@Repository
@Profile("demo")
class JdbcRegistrationOrganizationResolver(
    private val jdbc: JdbcClient,
) : RegistrationOrganizationResolver {
    override fun resolve(email: String): UUID {
        val domain = email.substringAfterLast("@", "").lowercase(Locale.ROOT)

        return jdbc
            .sql(
                """
                SELECT o.id
                FROM organization_domains d
                JOIN organizations o ON o.id = d.organization
                WHERE d.domain = CAST(:domain AS citext) AND o.listed
                """.trimIndent(),
            ).param("domain", domain)
            .query(UUID::class.java)
            .optional()
            .orElseThrow { RegistrationOrganizationUnavailable() }
    }
}
