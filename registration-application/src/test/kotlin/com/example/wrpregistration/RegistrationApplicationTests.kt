package com.example.wrpregistration

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer

@Testcontainers
@SpringBootTest
class RegistrationApplicationTests @Autowired constructor(
	private val jdbcTemplate: JdbcTemplate,
) {

	@Test
	fun `application context connects to PostgreSQL`() {
		val result = jdbcTemplate.queryForObject(
			"SELECT 1",
			Int::class.javaObjectType,
		)

		assertEquals(1, result)
	}

	@Test
	fun `flyway creates org table`() {
		val tableExists = jdbcTemplate.queryForObject(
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
		val tableExists = jdbcTemplate.queryForObject(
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

	companion object {

		@Container
		@ServiceConnection
		@JvmField
		val postgres = PostgreSQLContainer("postgres:18.6-alpine")
	}
}