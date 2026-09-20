package com.fit.fitnessapp.auth.adapter.in.web;

import com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort;
import com.fit.fitnessapp.auth.application.service.PersonalSettingsService;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@Profile("local")
@RequestMapping("/web-api/settings")
public class PersonalSettingsController {
    private final PersonalSettingsService settings;
    private final com.fit.fitnessapp.api.ChatCapabilityQuery chat;
    private final StorageView storage;
    public PersonalSettingsController(PersonalSettingsService settings,org.springframework.beans.factory.ObjectProvider<com.fit.fitnessapp.api.ChatCapabilityQuery> capabilities,
            org.springframework.core.env.Environment environment) {
        this.settings = settings;this.chat=capabilities.getIfAvailable(()->()->new com.fit.fitnessapp.api.ChatCapabilityQuery.Capability("DISABLED","DISABLED","", ""));
        var uri=java.net.URI.create(environment.getRequiredProperty("spring.datasource.url").substring(5));
        this.storage=new StorageView("PostgreSQL",uri.getHost(),uri.getPort()<0?5432:uri.getPort(),uri.getPath().substring(1));
    }
    public record StorageView(String engine,String host,int port,String database) {}
    public record Change(@NotBlank @Size(max=64) String timeZone, @NotNull @PositiveOrZero Long expectedVersion) {
        @JsonAnySetter public void unknown(String name, Object value) { throw new IllegalArgumentException("Unknown settings field"); }
    }
    public record SettingsView(String timeZone, long version, String aiProcessingMode,
                               Map<String, String> capabilities, Map<String, String> integrations,com.fit.fitnessapp.api.ChatCapabilityQuery.Capability chat, StorageView storage) {
        static SettingsView of(LocalInstallationPort.Settings settings,com.fit.fitnessapp.api.ChatCapabilityQuery.Capability chat, StorageView storage) {
            return new SettingsView(settings.timeZone(), settings.version(), chat.ready()?chat.processingMode():"DISABLED",
                    Map.of("chat", "AVAILABLE", "personalContext", "AVAILABLE", "questions", "AVAILABLE", "reviews", "AVAILABLE"),
                    Map.of("ai", chat.ready()?"AVAILABLE":"DISABLED", "embeddings", "DISABLED", "telegram", "DISABLED", "fatsecret", "DISABLED"),chat,storage);
        }
    }
    @GetMapping public SettingsView get(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) { return SettingsView.of(settings.get(principal),chat.capability(),storage); }
    @PatchMapping public SettingsView update(@AuthenticationPrincipal AuthenticatedUserPrincipal principal, @Valid @RequestBody Change change) {
        return SettingsView.of(settings.update(principal, change.timeZone(), change.expectedVersion()),chat.capability(),storage);
    }
}
