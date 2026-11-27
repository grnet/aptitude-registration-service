package dev.grnet.wrpregistration.application.code

interface ValidationCodeGenerator {
    /** Generates a new raw validation code and its persisted digest. */
    fun generate(): GeneratedValidationCode
}

class GeneratedValidationCode(
    val value: String,
    val hashHex: String,
) {
    init {
        require(value.isNotBlank()) {
            "Generated validation code must not be blank"
        }
        require(SHA256_HEX.matches(hashHex)) {
            "Validation code hash must be lowercase SHA-256 hexadecimal"
        }
    }

    override fun toString(): String =
        "GeneratedValidationCode(" +
            "value=[REDACTED], " +
            "hashHex=[REDACTED])"

    private companion object {
        val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    }
}
