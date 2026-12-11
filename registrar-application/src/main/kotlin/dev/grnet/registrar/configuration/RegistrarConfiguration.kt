package dev.grnet.registrar.configuration

import dev.grnet.registrar.application.RegistrarReviewService
import dev.grnet.registrar.infrastructure.registration.RegistrationApplicationInternalClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

@Configuration(proxyBeanMethods = false)
class RegistrarConfiguration {
    @Bean
    fun reviewService(
        builder: RestClient.Builder,
        @Value("\${registrar.registration-url}") url: String,
    ): RegistrarReviewService {
        val httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
        val requestFactory = JdkClientHttpRequestFactory(httpClient)
        requestFactory.setReadTimeout(Duration.ofSeconds(5))
        val client = builder.baseUrl(url).requestFactory(requestFactory).build()
        return RegistrarReviewService(RegistrationApplicationInternalClient(client))
    }

    @Bean
    fun registrarSecurity(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { requests ->
                requests
                    .requestMatchers("/api/v1/registrar/applications/**")
                    .access { authentication, _ ->
                        val jwt = (authentication.get() as? JwtAuthenticationToken)?.token
                        AuthorizationDecision(jwt != null && mayReview(jwt))
                    }.anyRequest()
                    .denyAll()
            }.oauth2ResourceServer { it.jwt(Customizer.withDefaults()) }
        return http.build()
    }
}

private fun mayReview(jwt: Jwt): Boolean {
    val realmAccess = jwt.claims["realm_access"] as? Map<*, *>
    val roles = realmAccess?.get("roles") as? Collection<*>
    return !jwt.subject.isNullOrBlank() &&
        jwt.audience.orEmpty().contains("wrp-registrar") &&
        jwt.claims["azp"] == "wrp-registrar-demo" &&
        roles?.contains("registrar") == true
}
