package dev.grnet.wrpregistration.infrastructure.security

import dev.grnet.wrpregistration.application.code.GeneratedValidationCode
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecureValidationCodeGeneratorTest {
    private val generator = SecureValidationCodeGenerator()

    @Test
    fun `generated code contains 256 random bits`() {
        val generated = generator.generate()

        val decoded =
            Base64
                .getUrlDecoder()
                .decode(generated.value)

        assertEquals(32, decoded.size)
    }

    @Test
    fun `generated code is URL safe without padding`() {
        val generated = generator.generate()

        assertTrue(URL_SAFE_CODE.matches(generated.value))
        assertFalse(generated.value.contains('='))
    }

    @Test
    fun `generated hash is SHA256 of delivered code value`() {
        val generated = generator.generate()
        val expectedHash =
            HexFormat.of().formatHex(
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(
                        generated.value.toByteArray(
                            StandardCharsets.UTF_8,
                        ),
                    ),
            )

        assertEquals(expectedHash, generated.hashHex)
    }

    @Test
    fun `successive generated codes and hashes are distinct`() {
        val generated = List(100) { generator.generate() }

        assertEquals(100, generated.map { it.value }.toSet().size)
        assertEquals(100, generated.map { it.hashHex }.toSet().size)
    }

    @Test
    fun `generated code string representation redacts value and hash`() {
        val generated = generator.generate()

        val representation = generated.toString()

        assertFalse(representation.contains(generated.value))
        assertFalse(representation.contains(generated.hashHex))
        assertEquals(
            "GeneratedValidationCode(" +
                "value=[REDACTED], hashHex=[REDACTED])",
            representation,
        )
    }

    @Test
    fun `generated code contract rejects blank value and malformed hash`() {
        assertFailsWith<IllegalArgumentException> {
            GeneratedValidationCode(
                value = " ",
                hashHex = "01".repeat(32),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            GeneratedValidationCode(
                value = "valid-code",
                hashHex = "not-a-sha256-hash",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            GeneratedValidationCode(
                value = "valid-code",
                hashHex = "AB".repeat(32),
            )
        }
    }

    private companion object {
        val URL_SAFE_CODE = Regex("^[A-Za-z0-9_-]{43}$")
    }
}
