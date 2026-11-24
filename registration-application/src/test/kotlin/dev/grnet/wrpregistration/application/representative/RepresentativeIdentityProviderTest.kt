package dev.grnet.wrpregistration.application.representative

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RepresentativeIdentityProviderTest {
    @Test
    fun `new identity retains required registration values`() {
        val identity =
            NewRepresentativeIdentity(
                email = "representative@example.com",
                firstName = "Maria",
                lastName = "Example",
                password = "secret-password",
            )

        assertEquals("representative@example.com", identity.email)
        assertEquals("Maria", identity.firstName)
        assertEquals("Example", identity.lastName)
        assertEquals("secret-password", identity.password)
    }

    @Test
    fun `new identity redacts password from string representation`() {
        val identity =
            NewRepresentativeIdentity(
                email = "representative@example.com",
                firstName = "Maria",
                lastName = "Example",
                password = "secret-password",
            )

        val representation = identity.toString()

        assertFalse(representation.contains("secret-password"))
        assertTrue(representation.contains("password=[REDACTED]"))
    }

    @Test
    fun `new identity rejects blank registration values`() {
        assertFailsWith<IllegalArgumentException> {
            identity(email = " ")
        }
        assertFailsWith<IllegalArgumentException> {
            identity(firstName = " ")
        }
        assertFailsWith<IllegalArgumentException> {
            identity(lastName = " ")
        }
        assertFailsWith<IllegalArgumentException> {
            identity(password = " ")
        }
    }

    private fun identity(
        email: String = "representative@example.com",
        firstName: String = "Maria",
        lastName: String = "Example",
        password: String = "secret-password",
    ): NewRepresentativeIdentity =
        NewRepresentativeIdentity(
            email = email,
            firstName = firstName,
            lastName = lastName,
            password = password,
        )
}
