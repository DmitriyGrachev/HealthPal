package com.fit.fitnessapp.support;

import com.fit.fitnessapp.FitnessAppApplication;
import com.fit.fitnessapp.infrastructure.runtime.LocalFlywayMigrationStrategy;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import java.util.*;

/** Full local UI on a marked disposable PostgreSQL. Never selects an owner's database. */
@Configuration(proxyBeanMethods = false) @TestComponent @EnableAutoConfiguration
@org.springframework.boot.context.properties.ConfigurationPropertiesScan("com.fit.fitnessapp")
@ComponentScan(basePackages = "com.fit.fitnessapp", excludeFilters = {
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = org.springframework.boot.context.TypeExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*Test\\$.*"),
        @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = TestComponent.class),
        @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {FitnessAppApplication.class, LocalFlywayMigrationStrategy.class})})
@EntityScan("com.fit.fitnessapp") @EnableJpaRepositories("com.fit.fitnessapp")
@Import(NativeJournalChatConfiguration.class)
public class NativeJournalTestApplication {
    public static Map<String, Object> properties() throws Exception {
        String url = System.getenv("HEALTHPAL_FULL_TEST_PG_URL");
        String user = System.getenv("HEALTHPAL_TEST_PG_USER"), password = System.getenv("HEALTHPAL_TEST_PG_PASSWORD");
        if (url == null || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/healthpal_full_test"))
            throw new IllegalStateException("Explicit loopback healthpal_full_test required");
        try (var c = java.sql.DriverManager.getConnection(url, user, password); var s = c.createStatement();
             var r = s.executeQuery("SELECT shobj_description(oid,'pg_database') FROM pg_database WHERE datname=current_database()")) {
            if (!r.next() || !"healthpal-disposable-full-test".equals(r.getString(1))) throw new IllegalStateException("Unmarked fixture");
        }
        Map<String, Object> values = new HashMap<>();
        values.put("spring.datasource.url", url); values.put("spring.datasource.username", user); values.put("spring.datasource.password", password);
        values.put("fitness.app.secret", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        values.put("fatsecret.token-encryption.key", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        values.put("fitness.app.auth-rate-limit.capacity", 500);
        values.put("spring.main.banner-mode", "off");
        values.put("app.jobs.worker.enabled", false);
        return values;
    }
    @Bean FlywayMigrationStrategy markedFixtureMigrations() {
        return flyway -> {
            try { properties(); } catch (Exception ex) { throw new IllegalStateException("Fixture validation failed", ex); }
            flyway.migrate();
        };
    }
    public static void main(String[] args) throws Exception {
        var values = properties();
        if (Arrays.asList(args).contains("--reset-fixture")) {
            try (var c = java.sql.DriverManager.getConnection((String) values.get("spring.datasource.url"),
                    (String) values.get("spring.datasource.username"), (String) values.get("spring.datasource.password")); var s = c.createStatement()) {
                s.executeUpdate("DELETE FROM local_installation"); s.executeUpdate("DELETE FROM users");
                s.executeUpdate("INSERT INTO local_installation(id) VALUES(1)");
            }
        }
        values.put("server.port", System.getenv().getOrDefault("HEALTHPAL_TEST_HTTP_PORT", "18084"));
        new SpringApplicationBuilder(NativeJournalTestApplication.class).profiles("local")
                .run(values.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new));
    }
}
