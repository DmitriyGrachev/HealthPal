package com.fit.fitnessapp.infrastructure.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.nio.file.Path;

@ConfigurationProperties("app.local")
public record LocalRuntimeProperties(SchemaAction schemaAction, Path backupManifest, boolean allowLegacyNutritionPurge, Path installationFile) {
    public enum SchemaAction { VALIDATE, INIT, UPGRADE }
    public LocalRuntimeProperties { if (schemaAction == null) schemaAction = SchemaAction.VALIDATE; }
}
