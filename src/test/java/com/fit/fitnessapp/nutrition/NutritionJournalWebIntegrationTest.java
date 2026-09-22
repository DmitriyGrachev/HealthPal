package com.fit.fitnessapp.nutrition;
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
import java.time.LocalDate;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.fit.fitnessapp.nutrition.NutritionJournalNativeIntegrationTest.*;

@SpringBootTest(classes = NativeJournalTestApplication.class) @AutoConfigureMockMvc @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "HEALTHPAL_FULL_TEST_PG_URL", matches = ".+")
class NutritionJournalWebIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) throws Exception { NativeJournalTestApplication.properties().forEach((k,v) -> registry.add(k, () -> v)); }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired ObjectMapper json; @Autowired NutritionJournal journal;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.fit.fitnessapp.nutrition.application.service.LocalFatSecretService live;
    @Test void personalNutritionRequiresSessionCsrfAndOwnIdsAndRejectsUnknownSnapshotFields() throws Exception {
        reset();
        try {
            mvc.perform(get("/web-api/nutrition/days/2026-09-18")).andExpect(status().isUnauthorized());
            var csrf = mvc.perform(get("/web-api/auth/csrf")).andReturn();
            var session = (MockHttpSession) csrf.getRequest().getSession();
            String token = json.readTree(csrf.getResponse().getContentAsString()).path("token").asString();
            mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN", token).contentType("application/json")
                    .content(json.writeValueAsString(Map.of("mode", "CREATE", "username", "nutrition_owner", "password", "Example123!", "email", "nutrition@example.invalid", "timeZone", "UTC")))).andExpect(status().isCreated());
            token = json.readTree(mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn().getResponse().getContentAsString()).path("token").asString();
            org.mockito.Mockito.when(live.status(org.mockito.ArgumentMatchers.anyLong())).thenReturn(new ExternalNutrition.Status(false,false,null));
            mvc.perform(get("/web-api/nutrition/fatsecret/status").session(session)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.enabled").value(false));
            mvc.perform(post("/web-api/nutrition/fatsecret/connect").session(session)).andExpect(status().isForbidden());
            org.mockito.Mockito.when(live.day(org.mockito.ArgumentMatchers.anyLong(),org.mockito.ArgumentMatchers.any())).thenThrow(new com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure("FATSECRET_NOT_CONNECTED"));
            mvc.perform(get("/web-api/nutrition/fatsecret/day?date=2026-09-18").session(session)).andExpect(status().isConflict())
                    .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("FATSECRET_NOT_CONNECTED"));
            var command = new NutritionJournal.Command(UUID.randomUUID(), NutritionJournal.Action.CREATE_MEAL, null, null, meal(LocalDate.of(2026,9,18), spec("65"), "150"), null, null, null, null);
            String valid = json.writeValueAsString(command);
            mvc.perform(post("/web-api/nutrition/commands").session(session).contentType("application/json").content(valid)).andExpect(status().isForbidden());
            var receipt = mvc.perform(post("/web-api/nutrition/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(valid)).andExpect(status().isOk()).andReturn();
            String id = json.readTree(receipt.getResponse().getContentAsString()).path("targetId").asString();
            mvc.perform(post("/web-api/nutrition/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(valid)).andExpect(status().isOk()).andExpect(jsonPath("$.targetId").value(id));
            mvc.perform(get("/web-api/nutrition/days/2026-09-18").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.totals.kcal.knownTotal").value(97.5));
            String extra = valid.replace("\"basisQuantity\":", "\"provider\":\"FatSecret\",\"basisQuantity\":");
            mvc.perform(post("/web-api/nutrition/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(extra)).andExpect(status().isBadRequest());
            long other = jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES('other_food','other-food@example.invalid','unused') RETURNING id", Long.class);
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, other);
            var foreign = journal.execute(other, epoch, new NutritionJournal.Command(UUID.randomUUID(), NutritionJournal.Action.CREATE_FOOD, null, null, null, spec("65"), null, null, null));
            mvc.perform(post("/web-api/nutrition/commands").session(session).header("X-CSRF-TOKEN", token).contentType("application/json")
                    .content(json.writeValueAsString(new NutritionJournal.Command(UUID.randomUUID(), NutritionJournal.Action.DELETE_FOOD, foreign.targetId(), foreign.afterVersion(), null, null, null, null, null)))).andExpect(status().isNotFound());
            mvc.perform(get("/web-api/nutrition/commands/" + foreign.commandId()).session(session)).andExpect(status().isNotFound());
        } finally { reset(); }
    }
    private void reset() { jdbc.update("DELETE FROM local_installation"); jdbc.update("DELETE FROM users"); jdbc.update("INSERT INTO local_installation(id) VALUES(1)"); }
}
