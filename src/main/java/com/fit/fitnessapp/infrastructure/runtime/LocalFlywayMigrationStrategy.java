package com.fit.fitnessapp.infrastructure.runtime;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

@Component
@Profile("local")
public class LocalFlywayMigrationStrategy implements FlywayMigrationStrategy {
    private final LocalRuntimeProperties properties;
    public LocalFlywayMigrationStrategy(LocalRuntimeProperties properties) { this.properties = properties; }

    @Override public void migrate(Flyway flyway) {
        var jdbc = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        requireDatabase(jdbc);
        java.net.URI target;
        try (var connection = flyway.getConfiguration().getDataSource().getConnection()) {
            target = LocalRuntimeConfiguration.database(connection.getMetaData().getURL());
        } catch (java.sql.SQLException ex) { throw new IllegalStateException("DATABASE_UNAVAILABLE: cannot read target metadata"); }
        LocalInstallationBinding.verify(properties.installationFile(), jdbc, target, false);
        var info = flyway.info();
        switch (properties.schemaAction()) {
            case VALIDATE -> {
                validateApplied(flyway);
                if (info.pending().length != 0) throw new IllegalStateException("DATABASE_UPGRADE_REQUIRED: normal startup does not apply migrations");
                if (info.current() == null) throw new IllegalStateException("DATABASE_SCHEMA_INCOMPATIBLE: initialize an empty database explicitly");
            }
            case INIT -> {
                Long objects = jdbc.queryForObject("""
                        SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                         WHERE n.nspname = 'public' AND c.relkind IN ('r','p','v','m','S','f')
                           AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass
                               AND d.objid = c.oid AND d.deptype = 'e')
                        """, Long.class);
                if (objects == null || objects != 0) throw new IllegalStateException("DATABASE_NOT_EMPTY: INIT is only for an empty application schema");
                flyway.migrate();
            }
            case UPGRADE -> {
                validateApplied(flyway);
                if (info.current() == null) throw new IllegalStateException("DATABASE_SCHEMA_INCOMPATIBLE: unknown existing schema");
                verifyBackup(flyway, jdbc, info.current());
                if (Arrays.stream(info.pending()).anyMatch(m -> m.getVersion() != null && "32".equals(m.getVersion().toString()))
                        && !properties.allowLegacyNutritionPurge())
                    throw new IllegalStateException("LEGACY_NUTRITION_PURGE_REQUIRES_ACKNOWLEDGEMENT: review migration V32");
                flyway.migrate();
            }
        }
        LocalInstallationBinding.verify(properties.installationFile(), jdbc, target, true);
    }
    static void validateApplied(Flyway flyway) {
        // Pending migrations are handled by the explicit action below. All applied history must match,
        // including future/missing migrations that Flyway's default validation can otherwise ignore.
        Flyway.configure().configuration(flyway.getConfiguration()).ignoreMigrationPatterns("*:pending").load().validate();
    }
    private void requireDatabase(JdbcTemplate jdbc) {
        Integer version = jdbc.queryForObject("SELECT current_setting('server_version_num')::int", Integer.class);
        if (version == null || version / 10000 != 16) throw new IllegalStateException("DATABASE_SCHEMA_INCOMPATIBLE: PostgreSQL 16 is required");
        Boolean vector = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector')", Boolean.class);
        if (!Boolean.TRUE.equals(vector)) throw new IllegalStateException("VECTOR_EXTENSION_MISSING: install pgvector before initialization");
        String schema = jdbc.queryForObject("SELECT current_schema()", String.class);
        if (!"public".equals(schema)) throw new IllegalStateException("DATABASE_SCHEMA_INCOMPATIBLE: public schema is required");
    }
    private void verifyBackup(Flyway flyway, JdbcTemplate jdbc, MigrationInfo current) {
        try {
            if (properties.backupManifest() == null) throw new IllegalArgumentException();
            Path manifest = properties.backupManifest().toAbsolutePath().normalize();
            var json = JsonMapper.builder().build().readTree(Files.readString(manifest));
            String archiveName = json.path("archive").asString();
            if (!Path.of(archiveName).getFileName().toString().equals(archiveName)) throw new IllegalArgumentException();
            Path archive = manifest.getParent().resolve(archiveName);
            byte[] digest;
            try (var input = Files.newInputStream(archive)) {
                var hash = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[65536]; int count;
                while ((count = input.read(buffer)) != -1) hash.update(buffer, 0, count);
                digest = hash.digest();
            }
            if (!HexFormat.of().formatHex(digest).equalsIgnoreCase(json.path("sha256").asString())) throw new IllegalArgumentException();
            String jdbcUrl;
            try (var connection = flyway.getConfiguration().getDataSource().getConnection()) { jdbcUrl = connection.getMetaData().getURL(); }
            var target = LocalRuntimeConfiguration.database(jdbcUrl);
            if (json.path("formatVersion").asInt() != 1
                    || !target.getHost().equalsIgnoreCase(json.path("database").path("host").asString())
                    || (target.getPort() < 0 ? 5432 : target.getPort()) != json.path("database").path("port").asInt()
                    || !target.getPath().substring(1).equals(json.path("database").path("name").asString())
                    || !current.getVersion().toString().equals(json.path("schemaVersion").asString()))
                throw new IllegalArgumentException();
            Boolean localTable = jdbc.queryForObject("SELECT to_regclass('public.local_installation') IS NOT NULL", Boolean.class);
            if (Boolean.TRUE.equals(localTable)) {
                String installationId = jdbc.queryForObject("SELECT installation_id::text FROM local_installation WHERE id = 1", String.class);
                if (!installationId.equals(json.path("installationId").asString())) throw new IllegalArgumentException();
            }
        } catch (Exception ex) {
            throw new IllegalStateException("BACKUP_INVALID: a verified backup of this target and schema is required");
        }
    }
}
