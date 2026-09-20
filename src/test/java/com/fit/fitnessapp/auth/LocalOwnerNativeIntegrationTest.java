package com.fit.fitnessapp.auth;

import com.fit.fitnessapp.auth.application.service.*;
import com.fit.fitnessapp.auth.application.port.out.LocalInstallationPort;
import com.fit.fitnessapp.auth.domain.*;
import com.fit.fitnessapp.auth.infrastructure.utils.JwtCore;
import com.fit.fitnessapp.support.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = NativeAuthTestApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "HEALTHPAL_TEST_PG_URL", matches = ".+")
class LocalOwnerNativeIntegrationTest {
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) throws Exception {
        NativeAuthTestDatabase.prepare().forEach((key, value) -> registry.add(key, () -> value));
    }
    @Autowired LocalOwnerBootstrapService owners;
    @Autowired PersonalSettingsService settings;
    @Autowired LocalInstallationPort installations;
    @Autowired UserTimeApi userTime;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired JwtCore jwt;
    @Autowired ObjectMapper json;
    @BeforeEach void reset() {
        jdbc.execute("TRUNCATE local_installation, user_roles, users RESTART IDENTITY");
        jdbc.update("INSERT INTO local_installation(id) VALUES (1)");
    }
    private AuthenticatedUserPrincipal create(String name) {
        return owners.setup(LocalSetupStatus.Mode.CREATE, name, "Example123!", name + "@example.invalid", "Europe/Chisinau");
    }

    @Test void setupIsAtomicUnderContentionAndFailureRollsBackRegistration() throws Exception {
        // A DB failure after registration must leave neither the account nor a binding behind.
        jdbc.execute("""
                CREATE FUNCTION reject_binding() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
                  RAISE EXCEPTION 'synthetic bind failure'; END $$;
                CREATE TRIGGER reject_binding BEFORE UPDATE ON local_installation FOR EACH ROW EXECUTE FUNCTION reject_binding()
                """);
        try {
            assertThatThrownBy(() -> create("rollback")).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
        } finally {
            jdbc.execute("DROP TRIGGER reject_binding ON local_installation; DROP FUNCTION reject_binding()");
        }
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<String> first = () -> { start.await(); try { create("owner"); return "created"; } catch (LocalOperationException ex) { return ex.code(); } };
            var a = pool.submit(first); var b = pool.submit(first); start.countDown();
            assertThat(java.util.List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("created", "SETUP_ALREADY_COMPLETED");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(1);
        assertThat(owners.status().state()).isEqualTo(LocalSetupStatus.State.READY);
    }

    @Test void timezoneVersionIncludesLegacyWritesAndExistingAccountsRequireExplicitBinding() {
        var owner = create("owner");
        var changed = settings.update(owner, "Europe/Paris", 0);
        assertThat(changed).isEqualTo(new LocalInstallationPort.Settings("Europe/Paris", 1));
        assertThat(settings.update(owner, "Europe/Paris", 0)).isEqualTo(changed);
        assertThatThrownBy(() -> settings.update(owner, "GMT+03:00", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(settings.get(owner)).isEqualTo(changed);
        assertThatThrownBy(() -> settings.update(owner, "Asia/Tokyo", 0)).isInstanceOf(LocalOperationException.class);
        userTime.setTimeZone(owner.userId(), "Asia/Tokyo");
        assertThat(settings.get(owner)).isEqualTo(new LocalInstallationPort.Settings("Asia/Tokyo", 2));
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, owner.userId())).isEqualTo("owner@example.invalid");
        jdbc.update("UPDATE local_installation SET owner_user_id = NULL, initialized_at = NULL");
        assertThat(owners.status().state()).isEqualTo(LocalSetupStatus.State.EXISTING_ACCOUNT_REQUIRED);
        var bound = owners.setup(LocalSetupStatus.Mode.USE_EXISTING, "owner", "Example123!", null, null);
        assertThat(bound.userId()).isEqualTo(owner.userId());
        assertThat(userTime.getTimeZone(owner.userId())).isEqualTo("Asia/Tokyo");
        jdbc.update("UPDATE local_installation SET owner_user_id = NULL, initialized_at = NULL");
        jdbc.update("INSERT INTO users(username,email,password) VALUES ('second','second@example.invalid','unused')");
        assertThat(owners.status().state()).isEqualTo(LocalSetupStatus.State.OWNER_SELECTION_REQUIRED);
    }

    @Test void sessionRotatesRequiresCsrfSeparatesBearerAndDiesWithOriginalIdentity() throws Exception {
        var csrfResult = mvc.perform(get("/web-api/auth/csrf")).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) csrfResult.getRequest().getSession();
        String beforeId = session.getId();
        String token = json.readTree(csrfResult.getResponse().getContentAsString()).path("token").asString();
        String body = """
                {"mode":"CREATE","username":"owner","password":"Example123!","email":"owner@example.invalid","timeZone":"UTC"}
                """;
        mvc.perform(post("/web-api/auth/setup").session(session).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/web-api/auth/setup").session(session).header("X-CSRF-TOKEN", token).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.owner.username").value("owner"))
                .andExpect(jsonPath("$.owner.lifecycleEpoch").doesNotExist());
        assertThat(session.getId()).isNotEqualTo(beforeId);
        mvc.perform(get("/web-api/auth/session").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/user/me/timezone").session(session)).andExpect(status().isUnauthorized());
        var owner = owners.login("owner", "Example123!");
        String bearer = jwt.generateToken(owner);
        mvc.perform(get("/api/v1/user/me/timezone").header("Authorization", "Bearer " + bearer)).andExpect(status().isOk());
        mvc.perform(get("/web-api/auth/session").header("Authorization", "Bearer " + bearer)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/web-api/settings").session(session).contentType("application/json").content("{\"timeZone\":\"UTC\",\"expectedVersion\":0}"))
                .andExpect(status().isForbidden());
        var fresh = mvc.perform(get("/web-api/auth/csrf").session(session)).andReturn();
        token = json.readTree(fresh.getResponse().getContentAsString()).path("token").asString();
        mvc.perform(patch("/web-api/settings").session(session).header("X-CSRF-TOKEN", token).contentType("application/json")
                .content("{\"timeZone\":\"Europe/Paris\",\"expectedVersion\":0,\"aiProcessingMode\":\"ON\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/web-api/auth/logout").session(session).header("X-CSRF-TOKEN", token)).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/web-api/auth/session")).andExpect(status().isUnauthorized());
        var loginCsrf = mvc.perform(get("/web-api/auth/csrf")).andReturn();
        var loggedIn = (MockHttpSession) loginCsrf.getRequest().getSession();
        token = json.readTree(loginCsrf.getResponse().getContentAsString()).path("token").asString();
        mvc.perform(post("/web-api/auth/login").session(loggedIn).header("X-CSRF-TOKEN", token).contentType("application/json")
                .content("{\"username\":\"owner\",\"password\":\"Example123!\"}")).andExpect(status().isOk());
        jdbc.update("DELETE FROM users WHERE id = ?", owner.userId());
        jdbc.update("INSERT INTO users(username,email,password) VALUES ('owner','new@example.invalid','unused')");
        mvc.perform(get("/web-api/auth/session").session(loggedIn)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/user/me/timezone").header("Authorization", "Bearer " + bearer)).andExpect(status().isUnauthorized());
        assertThat(owners.status().state()).isEqualTo(LocalSetupStatus.State.RECOVERY_REQUIRED);
    }
}
