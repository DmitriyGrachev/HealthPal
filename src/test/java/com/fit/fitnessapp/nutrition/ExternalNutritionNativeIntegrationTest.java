package com.fit.fitnessapp.nutrition;

import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import com.fit.fitnessapp.nutrition.adapter.out.api.FatSecretApiAdapter;
import com.fit.fitnessapp.nutrition.adapter.out.persistence.NutritionUserDataLifecycleParticipant;
import com.fit.fitnessapp.nutrition.application.service.LocalFatSecretService;
import com.fit.fitnessapp.nutrition.domain.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static com.fit.fitnessapp.nutrition.NutritionJournalNativeIntegrationTest.*;

@ExtendWith(OutputCaptureExtension.class)
class ExternalNutritionNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @DynamicPropertySource static void enabled(DynamicPropertyRegistry p) { p.add("fatsecret.enabled", () -> "true"); }
    @MockitoBean(name="fatSecretApiAdapter") FatSecretApiAdapter provider;
    @Autowired ApplicationContext app; @Autowired JdbcTemplate jdbc; @Autowired NutritionJournal journal;
    @Test void liveMixedTotalsConnectionFencesAndStorageBoundariesStayIndependent(CapturedOutput output) {
        var service = app.getBeanProvider(LocalFatSecretService.class).getIfAvailable();
        assertThat(service).as("Local FatSecret connector is available").isNotNull();
        String suffix=UUID.randomUUID().toString();
        long owner=jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,'unused') RETURNING id",Long.class,"live-"+suffix,suffix+"@example.invalid");
        try {
            UUID epoch=jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?",UUID.class,owner);
            var date=LocalDate.of(2026,9,18);
            var nativeMeal=journal.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.CREATE_MEAL,null,null,meal(date,spec("65"),"150"),null,null,null,null));
            when(provider.getAuthUrl(owner)).thenReturn("https://authentication.fatsecret.com/oauth/authorize?oauth_token=request-one");
            when(provider.exchangeToken("request-one","verified")).thenReturn(new FatSecretAuthResult(owner,new FatSecretToken("test-access","test-secret")));
            service.connect(owner,epoch,"session-one");
            assertThatThrownBy(()->service.callback(owner,epoch,"other-session","request-one","verified")).hasMessage("FATSECRET_AUTH_EXPIRED");
            verify(provider,never()).exchangeToken(anyString(),anyString());
            service.callback(owner,epoch,"session-one","request-one","verified");
            assertThatThrownBy(()->service.callback(owner,epoch,"session-one","request-one","verified")).hasMessage("FATSECRET_AUTH_EXPIRED");
            var connection=service.status(owner).connectionEpoch();
            String marker="restricted-live-marker-80735";
            var entries=List.of(new ExternalNutrition.Entry("42",marker,"1 serving","Breakfast",new FoodSpec.Macros(new BigDecimal("97.5"),null,null,null)),
                    new ExternalNutrition.Entry("43",marker+"-snack",null,"Other",new FoodSpec.Macros(BigDecimal.TEN,null,null,null)));
            when(provider.readDay(any(),eq(date))).thenReturn(entries);
            var nativeView=service.day(owner,date);
            assertThat(nativeView.totals().kcal().knownTotal()).isEqualByComparingTo("97.5");
            var selection=new ExternalNutrition.Selection(date,ExternalNutrition.Mode.MIXED,Set.of(),Set.of("42"),Set.of("42","43"),nativeView.own().version(),connection,0);
            var mixed=service.select(owner,epoch,selection);
            assertThat(mixed.totals().kcal().knownTotal()).isEqualByComparingTo("107.5");
            assertThat(mixed.totals().proteinG().missingLines()).isEqualTo(2);
            var lifecycle=app.getBean(NutritionUserDataLifecycleParticipant.class);
            assertThat(lifecycle.exportData(owner).values().toString()).doesNotContain(marker,"test-access","test-secret");
            for(String table:List.of("nutrition_external_selection","nutrition_connector_state","fatsecret_connection","fatsecret_day","nutrition_journal_day"))
                assertThat(jdbc.queryForList("SELECT to_jsonb(t)::text FROM "+table+" t WHERE user_id=?",String.class,owner).toString()).doesNotContain(marker);
            journal.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.UPDATE_MEAL,nativeMeal.targetId(),nativeMeal.afterVersion(),meal(date,spec("65"),"200"),null,null,null,null));
            assertThat(service.day(owner,date).needsReview()).isTrue();
            assertThat(service.day(owner,date).totals()).isNull();
            // Simulate a response finishing after disconnect; it must never reach the caller.
            when(provider.readDay(any(),eq(date))).thenAnswer(invocation->{service.disconnect(owner,epoch);return entries;});
            assertThatThrownBy(()->service.day(owner,date)).hasMessage("FATSECRET_CONNECTION_CHANGED");
            assertThat(service.status(owner).connected()).isFalse();
            assertThat(journal.day(owner,date).totals().kcal().knownTotal()).isEqualByComparingTo("130");
            service.connect(owner,epoch,"session-one"); service.disconnect(owner,epoch);
            assertThatThrownBy(()->service.callback(owner,epoch,"session-one","request-one","verified")).hasMessage("FATSECRET_CONNECTION_CHANGED");
            assertThat(output.getAll()).doesNotContain(marker);
        } finally {jdbc.update("DELETE FROM users WHERE id=?",owner);}
    }
}
