package us.myong.openhealth.infrastructure.security

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy

@Configuration
class ClinicSecurity {
    @Bean
    @Order(1)
    fun clinicFilterChain(http: HttpSecurity) = http.securityMatcher(CLINIC_PATH)
        .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        .csrf { it.ignoringRequestMatchers(CLINIC_PATH) }
        .authorizeHttpRequests { it.requestMatchers(HttpMethod.POST, CLINIC_PATH).authenticated().anyRequest().denyAll() }
        .oauth2ResourceServer { it.jwt {} }.build()
}
