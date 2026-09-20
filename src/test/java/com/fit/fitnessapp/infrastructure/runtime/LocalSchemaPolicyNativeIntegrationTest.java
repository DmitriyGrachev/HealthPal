package com.fit.fitnessapp.infrastructure.runtime;

import com.fit.fitnessapp.support.NativeAuthTestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class LocalSchemaPolicyNativeIntegrationTest {
    @TempDir Path migrations;

    @Test
    void pendingIsReadOnlyButChangedAndFutureHistoryAreRejected() throws Exception {
        var config = NativeAuthTestDatabase.prepare();
        var source = new DriverManagerDataSource((String) config.get("spring.datasource.url"),
                (String) config.get("spring.datasource.username"), (String) config.get("spring.datasource.password"));
        String schema = "healthpal_policy_" + UUID.randomUUID().toString().replace("-", "");
        var jdbc = new JdbcTemplate(source);
        String first = "CREATE TABLE sample(id int PRIMARY KEY);";
        Files.writeString(migrations.resolve("V1__first.sql"), first);
        Files.writeString(migrations.resolve("V2__second.sql"), "ALTER TABLE sample ADD COLUMN label text;");
        var configuration = Flyway.configure().dataSource(source).schemas(schema)
                .locations("filesystem:" + migrations.toAbsolutePath()).cleanDisabled(true);
        try {
            configuration.target("1").load().migrate();
            Flyway current = configuration.target("latest").load();
            LocalFlywayMigrationStrategy.validateApplied(current);
            assertThat(current.info().pending()).hasSize(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_schema=? AND column_name='label'",
                    Integer.class, schema)).isZero();

            Files.writeString(migrations.resolve("V1__first.sql"), first + "\n-- changed history");
            assertThatThrownBy(() -> LocalFlywayMigrationStrategy.validateApplied(configuration.load()))
                    .hasMessageContaining("checksum mismatch");
            Files.writeString(migrations.resolve("V1__first.sql"), first);
            configuration.load().migrate();
            Path older = Files.createDirectory(migrations.resolve("older"));
            Files.writeString(older.resolve("V1__first.sql"), first);
            Flyway olderApplication = configuration.locations("filesystem:" + older).load();
            assertThatThrownBy(() -> LocalFlywayMigrationStrategy.validateApplied(olderApplication))
                    .hasMessageContaining("not resolved locally");
        } finally {
            // Only this randomly named schema in the explicitly marked synthetic test database.
            jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
