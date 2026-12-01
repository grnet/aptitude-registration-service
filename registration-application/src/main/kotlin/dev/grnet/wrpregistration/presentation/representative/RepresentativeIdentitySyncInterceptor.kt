package dev.grnet.wrpregistration.presentation.representative

import dev.grnet.wrpregistration.application.representative.RepresentativeIdentityClaims
import dev.grnet.wrpregistration.application.representative.RepresentativeIdentitySynchronizer
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.servlet.HandlerInterceptor
import java.util.UUID

/**
 * Before every authenticated API request, copies the caller's name and
 * email address from the access token into the backend. The
 * authentication service is authoritative for them, and the API offers no
 * way to edit them.
 *
 * Anonymous requests, and tokens whose subject is not a User id, are left
 * alone.
 */
class RepresentativeIdentitySyncInterceptor(
    private val synchronizer: RepresentativeIdentitySynchronizer,
) : HandlerInterceptor {
    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any,
    ): Boolean {
        val authentication = SecurityContextHolder.getContext().authentication as? JwtAuthenticationToken ?: return true
        val jwt = authentication.token
        val keycloakId = runCatching { UUID.fromString(jwt.subject) }.getOrNull() ?: return true

        synchronizer.synchronize(
            RepresentativeIdentityClaims(
                keycloakId = keycloakId,
                email = jwt.getClaimAsString("email"),
                firstName = jwt.getClaimAsString("given_name"),
                lastName = jwt.getClaimAsString("family_name"),
            ),
        )
        return true
    }
}
