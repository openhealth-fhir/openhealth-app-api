package us.myong.openhealth.infrastructure.security

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy

const val CLINIC_PATH = "/api/emr/v1/openhealth.clinic.v1.{service}/{method}"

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

@Configuration
class ClinicalSecurity {
    // Leave multipart/related untouched for streaming STOW requests.
    @Bean
    fun multipartResolver() = org.springframework.web.multipart.support.StandardServletMultipartResolver()
        .apply { setStrictServletCompliance(true) }

    @Bean
    @Order(2)
    fun recordFilterChain(http: HttpSecurity) = http
        .securityMatcher("/api/ai/**", "/dicom-web/**", "/api/fhir", "/api/fhir/**", "/api/measurements/**",
            "/api/summary", "/api/summary/*", "/api/history", "/api/stats", "/api/codes/**")
        .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        .csrf { it.disable() }
        .authorizeHttpRequests {
            it.requestMatchers(HttpMethod.GET, "/api/ai/**").hasAuthority("SCOPE_ai.read")
                .requestMatchers(HttpMethod.GET, "/dicom-web/**").hasAuthority("SCOPE_emr.pacs.read")
                .requestMatchers(HttpMethod.POST, "/dicom-web/studies").hasAuthority("SCOPE_emr.pacs.write")
                .requestMatchers(HttpMethod.GET, "/api/measurements/**").hasAuthority("SCOPE_measurements.read")
                .requestMatchers("/api/measurements/**").hasAuthority("SCOPE_measurements.write")
                .requestMatchers(HttpMethod.GET, "/api/**").hasAuthority("SCOPE_fhir.read")
                .requestMatchers("/api/fhir", "/api/fhir/**").hasAuthority("SCOPE_fhir.write")
                .anyRequest().denyAll()
        }.oauth2ResourceServer { it.jwt {} }.build()
}
