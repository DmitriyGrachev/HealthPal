package com.fit.fitnessapp.infrastructure.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.support.ResourcePropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class LocalRuntimePolicyTest {
    @Test
    void localRejectsProviderOverridesBeforeCreatingAClient() throws Exception {
        var localProperties = new ResourcePropertySource("classpath:application-local.properties");
        var runner = new ApplicationContextRunner().withUserConfiguration(LocalRuntimeConfiguration.class)
                .withInitializer(context -> {
                    context.getEnvironment().setActiveProfiles("local");
                    context.getEnvironment().getPropertySources().addLast(localProperties);
                }).withPropertyValues("spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/healthpal_test",
                        "spring.datasource.username=test", "spring.datasource.password=test",
                        "fitness.app.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "fatsecret.token-encryption.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        runner.run(context -> assertThat(context).hasNotFailed());
        runner.withPropertyValues("app.ai.enabled=true").run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("fatsecret.enabled=true", "fatsecret.consumer-key=test-key", "fatsecret.consumer-secret=test-secret",
                        "fatsecret.callback-url=http://127.0.0.1:8080/web-api/nutrition/fatsecret/callback")
                .run(context -> assertThat(context).hasNotFailed());
        runner.withPropertyValues("fatsecret.enabled=true", "fatsecret.consumer-key=test-key", "fatsecret.consumer-secret=test-secret",
                        "fatsecret.callback-url=https://example.invalid/callback")
                .run(context -> assertThat(context).hasFailed());
        runner.withBean(ChatModel.class, () -> { throw new AssertionError("Provider must never be instantiated"); })
                .run(context -> assertThat(context.getStartupFailure()).hasMessageContaining("external provider beans must be absent"));
    }
}
