package com.fit.fitnessapp.support;

import com.fit.fitnessapp.auth.adapter.in.web.PersonalExportController;
import com.fit.fitnessapp.auth.adapter.out.persistence.AuthUserDataLifecycleParticipant;
import com.fit.fitnessapp.auth.application.port.out.UserIdentityLifecyclePort;
import com.fit.fitnessapp.auth.application.service.UserDataExportManifestService;
import com.fit.fitnessapp.auth.domain.UserIdentityData;
import com.fit.fitnessapp.knowledge.adapter.out.persistence.KnowledgeUserDataLifecycleParticipant;
import com.fit.fitnessapp.experiment.adapter.out.persistence.ExperimentUserDataLifecycleParticipant;
import com.fit.fitnessapp.job.adapter.out.persistence.DurableJobUserDataLifecycleParticipant;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Optional;

/** Real export participants over the vector-free disposable fixture; not a full application context. */
@Configuration(proxyBeanMethods=false) @org.springframework.boot.test.context.TestComponent
@Import({PersonalExportController.class,UserDataExportManifestService.class,AuthUserDataLifecycleParticipant.class,
    KnowledgeUserDataLifecycleParticipant.class,ExperimentUserDataLifecycleParticipant.class,DurableJobUserDataLifecycleParticipant.class})
public class NativeExportConfiguration {
    @Bean UserIdentityLifecyclePort fixtureExportIdentity(JdbcTemplate jdbc) {
        return new UserIdentityLifecyclePort() {
            public Optional<UserIdentityData> findById(Long id) {
                return jdbc.query("SELECT id,email,username FROM users WHERE id=?",(r,n)->new UserIdentityData(r.getLong(1),r.getString(2),r.getString(3)),id).stream().findFirst();
            }
            public Optional<UserIdentityData> findByIdForUpdate(Long id) { throw new UnsupportedOperationException("Export-only fixture"); }
            public void deleteById(Long id) { throw new UnsupportedOperationException("Export-only fixture"); }
        };
    }
}
