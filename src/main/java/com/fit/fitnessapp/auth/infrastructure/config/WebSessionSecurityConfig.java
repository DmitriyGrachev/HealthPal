package com.fit.fitnessapp.auth.infrastructure.config;

import com.fit.fitnessapp.auth.application.service.LocalOwnerBootstrapService;
import com.fit.fitnessapp.auth.application.service.UserDetailsService;
import com.fit.fitnessapp.auth.infrastructure.utils.*;
import com.fit.fitnessapp.exception.ApiErrorResponseWriter;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;

@Configuration(proxyBeanMethods = false)
@Profile("local")
public class WebSessionSecurityConfig {
    @Bean public HttpSessionSecurityContextRepository webSecurityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
    @Bean public HttpSessionCsrfTokenRepository webCsrfTokenRepository() {
        var repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-CSRF-TOKEN");
        return repository;
    }
    @Bean @Order(1)
    public SecurityFilterChain webSessionChain(HttpSecurity http, LocalOwnerBootstrapService owners, UserDetailsService users,
            ApiErrorResponseWriter errors, AuthRateLimitFilter rateLimit, HttpSessionSecurityContextRepository context,
            HttpSessionCsrfTokenRepository csrf) throws Exception {
        var csrfHandler = new CsrfTokenRequestAttributeHandler();
        http.securityMatcher("/web-api/**")
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(s -> s.requireExplicitSave(true).securityContextRepository(context))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable).cors(AbstractHttpConfigurer::disable)
                .csrf(s -> s.csrfTokenRepository(csrf).csrfTokenRequestHandler(csrfHandler))
                .exceptionHandling(s -> s.authenticationEntryPoint((req, res, ex) ->
                        errors.write(req, res, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication required"))
                        .accessDeniedHandler((req, res, ex) -> errors.write(req, res, HttpStatus.FORBIDDEN,
                                ex instanceof CsrfException ? "CSRF_INVALID" : "FORBIDDEN", "Request could not be authorized")))
                .authorizeHttpRequests(s -> s
                        .requestMatchers("/web-api/auth/setup-status", "/web-api/auth/csrf", "/web-api/auth/setup", "/web-api/auth/login").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(rateLimit, AuthorizationFilter.class)
                .addFilterBefore(new LocalOwnerIdentityFilter(owners, users, errors), AuthorizationFilter.class);
        return http.build();
    }
}
