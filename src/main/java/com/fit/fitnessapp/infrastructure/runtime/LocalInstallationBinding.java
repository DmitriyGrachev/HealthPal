package com.fit.fitnessapp.infrastructure.runtime;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;

/** Binds the external configuration to one database before the HTTP server becomes ready. */
final class LocalInstallationBinding {
    private LocalInstallationBinding() {}

    static void verify(Path file, JdbcTemplate jdbc, URI target, boolean create) {
        try {
            if (file == null) throw new IllegalArgumentException();
            boolean exists = Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT to_regclass('public.local_installation') IS NOT NULL", Boolean.class));
            String id = exists ? jdbc.queryForObject("SELECT installation_id::text FROM local_installation WHERE id=1", String.class) : null;
            var mapper = JsonMapper.builder().build();
            Path path = file.toAbsolutePath().normalize();
            int port = target.getPort() < 0 ? 5432 : target.getPort();
            if (Files.exists(path)) {
                var binding = mapper.readTree(Files.readAllBytes(path));
                if (id == null || !id.equals(binding.path("installationId").asString())
                        || !target.getHost().equalsIgnoreCase(binding.path("database").path("host").asString())
                        || port != binding.path("database").path("port").asInt()
                        || !target.getPath().substring(1).equals(binding.path("database").path("name").asString()))
                    throw new IllegalArgumentException();
            } else if (create) {
                if (id == null) throw new IllegalArgumentException();
                Files.createDirectories(path.getParent());
                var binding = Map.of("installationId", id, "applicationVersion", "0.0.1-SNAPSHOT",
                        "database", Map.of("host", target.getHost(), "port", port, "name", target.getPath().substring(1)));
                Files.writeString(path, mapper.writeValueAsString(binding), StandardOpenOption.CREATE_NEW);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("INSTALLATION_MISMATCH: check installation.json and the explicitly selected database; use a separate config directory for a restored copy");
        }
    }
}
