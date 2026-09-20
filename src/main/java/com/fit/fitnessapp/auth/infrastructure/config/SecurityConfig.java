package com.fit.fitnessapp.auth.infrastructure.config;

import com.fit.fitnessapp.auth.infrastructure.utils.AuthRateLimitFilter;
import com.fit.fitnessapp.auth.infrastructure.utils.TokenFilter;
import com.fit.fitnessapp.exception.ApiErrorResponseWriter;
import com.fit.fitnessapp.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SecurityProperties.class)
@RequiredArgsConstructor
public class SecurityConfig {

    private final TokenFilter tokenFilter;
    private final org.springframework.core.env.Environment environment;
    private final org.springframework.beans.factory.ObjectProvider<com.fit.fitnessapp.auth.application.service.LocalOwnerBootstrapService> localOwners;
    private final com.fit.fitnessapp.auth.application.service.UserDetailsService users;
    private final SecurityProperties securityProperties;
    private final ApiErrorResponseWriter errorResponseWriter;

    @Bean
    @org.springframework.core.annotation.Order(2)
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        boolean local = environment.matchesProfiles("local");
        http
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                errorResponseWriter.write(
                                        request,
                                        response,
                                        UNAUTHORIZED,
                                        ErrorCode.UNAUTHORIZED,
                                        "Authentication required"))
                        .accessDeniedHandler((request, response, exception) ->
                                errorResponseWriter.write(
                                        request,
                                        response,
                                        FORBIDDEN,
                                        ErrorCode.FORBIDDEN,
                                        "Access denied")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/app/**", "/error").permitAll()
                        .requestMatchers("/auth/register").access((authentication, context) -> new org.springframework.security.authorization.AuthorizationDecision(!local))
                        // All-user report generation is an operational batch action.
                        .requestMatchers(HttpMethod.GET, "/api/v1/week", "/api/v1/month").hasRole("ADMIN")
                        // File import API is limited to VIP users because it can mutate workout data in bulk.
                        .requestMatchers("/api/v1/workout-import/**").hasRole("VIP")
                        // Dev/test operational endpoints are restricted to administrators.
                        .requestMatchers("/test/**").hasRole("ADMIN")
                        // Health is public for runtime probes; other actuator endpoints expose operational data.
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        // Generated API docs expose route and schema metadata; keep them behind admin access.
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").hasRole("ADMIN")
                        // FatSecret redirects users here without an application JWT.
                        .requestMatchers("/api/v1/nutrition/callback").permitAll()
                        // Preflight requests are handled by the configured CORS policy before auth.
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Authentication endpoints must stay public so users can register and obtain JWTs.
                        .requestMatchers("/auth/**").permitAll()
                        // Every other API requires a valid JWT.
                        .anyRequest().authenticated()
                )
                .addFilterBefore(authRateLimitFilter(), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(tokenFilter, UsernamePasswordAuthenticationFilter.class);

        if (local) {
            http.addFilterBefore(new com.fit.fitnessapp.auth.infrastructure.utils.LocalOwnerIdentityFilter(
                    localOwners.getObject(), users, errorResponseWriter), org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        }
        return http.build();
    }

    @Bean
    public AuthRateLimitFilter authRateLimitFilter() {
        return new AuthRateLimitFilter(securityProperties, errorResponseWriter);
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<TokenFilter> tokenFilterRegistration() {
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(tokenFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<AuthRateLimitFilter> authRateLimitRegistration(AuthRateLimitFilter filter) {
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(securityProperties.cors().allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Accept", "Origin", "Idempotency-Key"));
        configuration.setExposedHeaders(List.of("Authorization"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
            return config.getAuthenticationManager();
    }

}

