package com.fit.fitnessapp.memory.infrastructure.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.memory.embeddings-enabled", havingValue = "true", matchIfMissing = true)
public class MemoryConfig {

    @Bean
    public PgVectorStore vectorStore(
            JdbcTemplate jdbcTemplate,
            @Qualifier("openAiEmbeddingModel") EmbeddingModel embeddingModel) {
        return PgVectorStore.builder(jdbcTemplate, embeddingModel)
                .dimensions(2048)
                .vectorTableName("user_memory")
                .initializeSchema(false)
                .build();
    }
}
