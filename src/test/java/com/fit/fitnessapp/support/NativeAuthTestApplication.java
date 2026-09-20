package com.fit.fitnessapp.support;

import com.fit.fitnessapp.auth.adapter.in.web.*;
import com.fit.fitnessapp.auth.adapter.out.persistence.*;
import com.fit.fitnessapp.auth.adapter.out.persistence.entity.user.User;
import com.fit.fitnessapp.auth.adapter.out.persistence.repository.UserRepository;
import com.fit.fitnessapp.auth.application.service.*;
import com.fit.fitnessapp.auth.infrastructure.config.*;
import com.fit.fitnessapp.auth.infrastructure.utils.*;
import com.fit.fitnessapp.exception.*;
import com.fit.fitnessapp.infrastructure.web.AppShellController;
import com.fit.fitnessapp.infrastructure.web.AppAssetConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import java.time.Clock;

/** Real auth module on an explicitly supplied disposable PostgreSQL, without Docker or vector fixtures. */
@Configuration(proxyBeanMethods = false) @org.springframework.boot.test.context.TestComponent
@EnableAutoConfiguration
@EntityScan(basePackageClasses = User.class)
@EnableJpaRepositories(basePackageClasses = UserRepository.class)
@Import({SecurityConfig.class, WebSessionSecurityConfig.class, TokenFilter.class, JwtCore.class,
        WebSessionAuthController.class, PersonalSettingsController.class, LocalWebExceptionHandler.class,
        GlobalExceptionHandler.class, ApiErrorResponseWriter.class, AppShellController.class, AppAssetConfiguration.class,
        LocalOwnerBootstrapService.class, PersonalSettingsService.class, RegisterService.class,
        UserDetailsService.class, LoginService.class, CurrentUserService.class, UserTimeController.class,
        UserAuthenticationAdapter.class, UserPersistenceAdapter.class, UserTimeApiAdapter.class, LocalInstallationJdbcAdapter.class})
public class NativeAuthTestApplication {
    @Bean Clock clock() { return Clock.systemUTC(); }
    public static void main(String[] args) throws Exception {
        var properties = NativeAuthTestDatabase.prepare();
        if (java.util.Arrays.asList(args).contains("--reset-fixture")) {
            try (var connection = java.sql.DriverManager.getConnection((String)properties.get("spring.datasource.url"),
                    (String)properties.get("spring.datasource.username"), (String)properties.get("spring.datasource.password"));
                 var statement = connection.createStatement()) {
                statement.execute("TRUNCATE local_installation, user_roles, users RESTART IDENTITY; INSERT INTO local_installation(id) VALUES (1)");
            }
        }
        properties.put("server.port", System.getenv().getOrDefault("HEALTHPAL_TEST_HTTP_PORT", "18080"));
        var arguments = properties.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new);
        new SpringApplicationBuilder(NativeAuthTestApplication.class).profiles("local").run(arguments);
    }
}
