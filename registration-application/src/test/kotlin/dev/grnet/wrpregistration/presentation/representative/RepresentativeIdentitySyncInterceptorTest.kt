package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityClaims
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentitySynchronizer
import org.junit.jupiter.api.AfterEach
import org.mockito.Mockito
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.core.authority.AuthorityUtils
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertTrue

class RepresentativeIdentitySyncInterceptorTest {
    private val synchronizer = Mockito.mock(RepresentativeIdentitySynchronizer::class.java)
    private val interceptor = RepresentativeIdentitySyncInterceptor(synchronizer)

    @AfterEach
    fun clearSecurityContext() {
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `passes the name and email claims of the token to the synchronizer`() {
        val keycloakId = UUID.randomUUID()
        authenticate(
            jwt(keycloakId.toString()) {
                it
                    .claim("email", "eleni@grnet.gr")
                    .claim("given_name", "Eleni")
                    .claim("family_name", "Papadopoulou")
            },
        )

        assertTrue(preHandle())

        Mockito.verify(synchronizer).synchronize(
            RepresentativeIdentityClaims(keycloakId, "eleni@grnet.gr", "Eleni", "Papadopoulou"),
        )
    }

    @Test
    fun `anonymous requests and non-User subjects are not synchronized`() {
        SecurityContextHolder.getContext().authentication =
            AnonymousAuthenticationToken("key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"))
        assertTrue(preHandle())

        authenticate(jwt("service-account-trust-services") { it })
        assertTrue(preHandle())

        Mockito.verifyNoInteractions(synchronizer)
    }

    private fun preHandle(): Boolean = interceptor.preHandle(MockHttpServletRequest(), MockHttpServletResponse(), Any())

    private fun authenticate(jwt: Jwt) {
        SecurityContextHolder.getContext().authentication = JwtAuthenticationToken(jwt)
    }

    private fun jwt(
        subject: String,
        claims: (Jwt.Builder) -> Jwt.Builder,
    ): Jwt =
        claims(
            Jwt
                .withTokenValue("token")
                .header("alg", "none")
                .subject(subject),
        ).build()
}
