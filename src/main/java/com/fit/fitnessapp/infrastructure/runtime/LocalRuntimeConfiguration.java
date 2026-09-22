package com.fit.fitnessapp.infrastructure.runtime;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import java.net.URI;
import java.util.Base64;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@Profile("local")
public class LocalRuntimeConfiguration {
    @Bean
    static BeanFactoryPostProcessor localConfigurationGuard(Environment environment) {
        // Fail before provider beans or the server can be created, including direct JAR launches.
        return beanFactory -> {
            validate(environment);
            for (Class<?> type : List.of(org.springframework.ai.chat.model.ChatModel.class,
                    org.springframework.ai.embedding.EmbeddingModel.class,
                    org.springframework.ai.vectorstore.VectorStore.class,
                    org.telegram.telegrambots.meta.generics.TelegramClient.class)) {
                var names=beanFactory.getBeanNamesForType(type,false,false);
                boolean chatAllowed=type==org.springframework.ai.chat.model.ChatModel.class
                        && com.fit.fitnessapp.ai.ConversationAiConfiguration.ready(environment)
                        && names.length==1 && names[0].equals("conversationChatModel");
                if (names.length != 0 && !chatAllowed)
                    throw new IllegalStateException("CONFIG_INVALID: external provider beans must be absent in local mode: " + type.getSimpleName());
            }
        };
    }
    static void validate(Environment env) {
        if (env.matchesProfiles("dev", "test")) throw new IllegalStateException("CONFIG_INVALID: local cannot be combined with dev/test");
        if (!"127.0.0.1".equals(env.getProperty("server.address"))) throw new IllegalStateException("CONFIG_INVALID: local must bind to 127.0.0.1");
        boolean chat=env.getProperty("app.chat.enabled",Boolean.class,false);
        if(!chat && env.getProperty("app.ai.allow-sensitive-external-egress",Boolean.class,false))
            throw new IllegalStateException("CONFIG_INVALID: external chat processing requires explicit chat enablement");
        boolean worker=env.getProperty("app.jobs.worker.enabled",Boolean.class,false);
        if(worker && (!chat || !"CHAT_TURN".equals(env.getProperty("app.jobs.worker.allowed-types"))))
            throw new IllegalStateException("CONFIG_INVALID: local worker must be restricted to CHAT_TURN");
        for (String flag : List.of("app.ai.enabled", "app.ai.experiment-draft-enabled",
                "app.memory.embeddings-enabled", "app.memory.knowledge-events-enabled", "telegram.bot.enabled",
                "telegram.outbox.worker.enabled", "fatsecret.config-check.enabled",
                "app.reports.scheduling.enabled", "memory.cleanup.enabled",
                "app.knowledge.consistency-refresh.enabled", "spring.modulith.events.republish-outstanding-events-on-restart",
                "spring.modulith.events.jdbc.schema-initialization.enabled", "spring.ai.vectorstore.pgvector.initialize-schema")) {
            if (!"false".equalsIgnoreCase(env.getProperty(flag))) throw new IllegalStateException("CONFIG_INVALID: " + flag + " must be false");
        }
        for (String cron : List.of("app.reports.weekly-cron", "app.reports.monthly-cron"))
            if (!"-".equals(env.getProperty(cron))) throw new IllegalStateException("CONFIG_INVALID: report schedules must be disabled");
        if (env.getProperty("fatsecret.enabled", Boolean.class, false)) {
            for (String property : List.of("fatsecret.consumer-key", "fatsecret.consumer-secret"))
                if (env.getProperty(property, "").isBlank()) throw new IllegalStateException("CONFIG_MISSING: FatSecret OAuth 1.0 credentials required");
            String expected = "http://127.0.0.1:" + env.getProperty("server.port", "8080") + "/web-api/nutrition/fatsecret/callback";
            if (!expected.equals(env.getProperty("fatsecret.callback-url")))
                throw new IllegalStateException("CONFIG_INVALID: FatSecret callback must use this local server's session endpoint");
        }
        if (!"validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto"))
                || !"true".equals(env.getProperty("spring.flyway.enabled"))
                || !"never".equals(env.getProperty("spring.sql.init.mode")))
            throw new IllegalStateException("CONFIG_INVALID: local schema guards must stay enabled");
        database(env.getRequiredProperty("spring.datasource.url"));
        if (env.getRequiredProperty("spring.datasource.username").isBlank() || env.getRequiredProperty("spring.datasource.password").isBlank())
            throw new IllegalStateException("CONFIG_MISSING: database credentials are required");
        key(env.getRequiredProperty("fitness.app.secret"), true);
        key(env.getRequiredProperty("fatsecret.token-encryption.key"), false);
    }
    private static void key(String encoded, boolean signing) {
        try {
            int bytes = Base64.getDecoder().decode(encoded).length;
            if (signing ? bytes < 32 : bytes != 16 && bytes != 24 && bytes != 32) throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(signing ? "CONFIG_INVALID: signing key must contain at least 32 bytes" : "ENCRYPTION_KEY_REQUIRED: provide the installation's original AES key");
        }
    }
    static URI database(String url) {
        try {
            if (!url.startsWith("jdbc:postgresql://")) throw new IllegalArgumentException();
            URI uri = URI.create(url.substring(5));
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getFragment() != null
                    || uri.getPath() == null || !uri.getPath().matches("/[A-Za-z0-9_\\-]+")) throw new IllegalArgumentException();
            return uri;
        } catch (IllegalArgumentException ex) { throw new IllegalStateException("CONFIG_INVALID: use an explicit PostgreSQL host, port and database without URL credentials or parameters"); }
    }
}
