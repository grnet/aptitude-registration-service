package dev.grnet.wrpregistration.infrastructure.security

import dev.grnet.wrpregistration.application.code.GeneratedValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

class SecureValidationCodeGenerator(
    private val secureRandom: SecureRandom = SecureRandom(),
) : ValidationCodeGenerator {
    override fun generate(): GeneratedValidationCode {
        val randomBytes = ByteArray(CODE_BYTES)
        secureRandom.nextBytes(randomBytes)

        val value =
            Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes)

        val hash =
            MessageDigest
                .getInstance("SHA-256")
                .digest(
                    value.toByteArray(StandardCharsets.UTF_8),
                )

        return GeneratedValidationCode(
            value = value,
            hashHex = HexFormat.of().formatHex(hash),
        )
    }

    private companion object {
        const val CODE_BYTES = 32
    }
}
