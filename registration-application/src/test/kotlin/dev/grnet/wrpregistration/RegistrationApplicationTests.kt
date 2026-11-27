package dev.grnet.wrpregistration

import dev.grnet.wrpregistration.application.code.CodeValidationService
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordService
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityProvider
import dev.grnet.wrpregistration.application.representative.RepresentativeRegistrationService
import dev.grnet.wrpregistration.infrastructure.identity.KeycloakAdminAccessTokenProvider
import dev.grnet.wrpregistration.infrastructure.notification.MailValidationCodeDelivery
import dev.grnet.wrpregistration.infrastructure.security.SecureValidationCodeGenerator
import org.junit.jupiter.api.Test
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
class RegistrationApplicationTests
    @Autowired
    constructor(
        private val jdbcTemplate: JdbcTemplate,
        private val mockMvc: MockMvc,
        private val controlledRegistrationRecordService: ControlledRegistrationRecordService,
        private val codeValidationService: CodeValidationService,
        private val representativeIdentityProvider: RepresentativeIdentityProvider,
        private val keycloakAdminAccessTokenProvider: KeycloakAdminAccessTokenProvider,
        private val representativeRegistrationService: RepresentativeRegistrationService,
        private val validationCodeGenerator: ValidationCodeGenerator,
        private val validationCodeDelivery: ValidationCodeDelivery,
    ) {
        @Test
        fun `health endpoint is publicly accessible`() {
            mockMvc
                .perform(
                    get("/actuator/health"),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.status").value("UP"))
        }

        @Test
        fun `application context connects to PostgreSQL`() {
            val result =
                jdbcTemplate.queryForObject(
                    "SELECT 1",
                    Int::class.javaObjectType,
                )

            assertEquals(1, result)
        }

        @Test
        fun `application context wires controlled record service`() {
            assertNotNull(controlledRegistrationRecordService)
        }

        @Test
        fun `application context wires transactional code validation`() {
            assertNotNull(representativeIdentityProvider)
            assertNotNull(keycloakAdminAccessTokenProvider)
            assertTrue(AopUtils.isAopProxy(codeValidationService))
        }

        @Test
        fun `application context wires representative registration`() {
            assertTrue(AopUtils.isAopProxy(representativeRegistrationService))
            assertTrue(validationCodeGenerator is SecureValidationCodeGenerator)
            assertTrue(validationCodeDelivery is MailValidationCodeDelivery)
        }

        @Test
        fun `flyway creates org table`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                    	SELECT 1
                    	FROM information_schema.tables
                    	WHERE table_schema = 'public'
                    	  AND table_name = 'organizations'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )
            assertEquals(true, tableExists)
        }

        @Test
        fun `flyway creates representatives table`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'representatives'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )

            assertEquals(true, tableExists)
        }

        @Test
        fun `flyway creates applications table`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'applications'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )

            assertEquals(true, tableExists)
        }

        @Test
        fun `flyway creates application transitions table`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'application_transitions'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )

            assertEquals(true, tableExists)
        }

        @Test
        fun `flyway creates registration records table`() {
            val tableExists =
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name = 'registration_records'
                    )
                    """.trimIndent(),
                    Boolean::class.javaObjectType,
                )

            assertEquals(true, tableExists)
        }

        companion object {
            @Container
            @ServiceConnection
            @JvmField
            val postgres = PostgreSQLContainer("postgres:18.6-alpine")
        }
    }
