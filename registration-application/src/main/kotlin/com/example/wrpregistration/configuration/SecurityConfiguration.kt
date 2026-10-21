package com.example.wrpregistration.configuration

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class SecurityConfiguration {

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
    ): SecurityFilterChain {
        http
            .csrf { csrf ->
                csrf.disable()
            }
            .sessionManagement { sessions ->
                sessions.sessionCreationPolicy(
                    SessionCreationPolicy.STATELESS,
                )
            }
            .authorizeHttpRequests { authorization ->
                authorization
                    .requestMatchers(
                        "/actuator/health",
                        "/actuator/health/**",
                    )
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/v1/wrp",
                        "/api/v1/wrp/**",
                    )
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/representatives",
                        "/api/v1/codes/validate",
                    )
                    .permitAll()
                    .anyRequest()
                    .authenticated()
            }
            .oauth2ResourceServer { resourceServer ->
                resourceServer.jwt(
                    Customizer.withDefaults(),
                )
            }

        return http.build()
    }
}