package com.fit.fitnessapp.workout;

import com.fit.fitnessapp.support.NativeJournalTestApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = NativeJournalTestApplication.class)
@AutoConfigureMockMvc @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "HEALTHPAL_FULL_TEST_PG_URL", matches = ".+")
class WorkoutJournalWebIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) throws Exception {
        NativeJournalTestApplication.properties().forEach((k, v) -> registry.add(k, () -> v));
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    @Test void sessionCommandsValidateShapeRequireCsrfAndReturnRepeatableReceipts() throws Exception {
        jdbc.update("DELETE FROM local_installation"); jdbc.update("DELETE FROM users"); jdbc.update("INSERT INTO local_installation(id) VALUES(1)");
        try {
            mvc.perform(get("/web-api/workouts/day")).andExpect(status().isUnauthorized());
            var csrf = mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session = (MockHttpSession) csrf.getRequest().getSession();
            String token = json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN", token).contentType("application/json")
                    .content(json.writeValueAsString(Map.of("mode", "CREATE", "username", "workout_owner", "password", "Example123!", "email", "workout@example.invalid", "timeZone", "UTC"))))
                    .andExpect(status().isCreated());
            token = json.readTree(mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn().getResponse().getContentAsString()).path("token").asString();
            var body = new LinkedHashMap<String, Object>(Map.of("commandId", UUID.randomUUID(), "action", "CREATE", "draft",
                    Map.of("date", "2026-09-18", "title", "Силовая", "exercises", List.of(Map.of("name", "Присед", "sets", List.of(Map.of("reps", 8, "weightKg", 60)))), "cardio", List.of())));
            String valid = json.writeValueAsString(body);
            mvc.perform(post("/web-api/workouts/commands").session(session).contentType("application/json").content(valid)).andExpect(status().isForbidden());
            var saved = mvc.perform(post("/web-api/workouts/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(valid))
                    .andExpect(status().isOk()).andReturn();
            String key = json.readTree(saved.getResponse().getContentAsString()).path("targetKey").asString();
            mvc.perform(post("/web-api/workouts/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(valid))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.targetKey").value(key));
            body.put("owner", 123);
            mvc.perform(post("/web-api/workouts/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(json.writeValueAsString(body)))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/web-api/workouts/day?date=2026-09-18").session(session)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.entries.length()").value(1)).andExpect(jsonPath("$.knownVolumeKg").value(480));
        } finally { jdbc.update("DELETE FROM local_installation"); jdbc.update("DELETE FROM users"); jdbc.update("INSERT INTO local_installation(id) VALUES(1)"); }
    }
}
