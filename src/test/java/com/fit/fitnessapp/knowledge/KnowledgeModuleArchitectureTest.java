package com.fit.fitnessapp.knowledge;

import com.fit.fitnessapp.FitnessAppApplication;
import com.fit.fitnessapp.knowledge.api.KnowledgeClaimChangedEvent;
import com.fit.fitnessapp.knowledge.context.UserContextQuery;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeModuleArchitectureTest {
    private final ApplicationModules modules = ApplicationModules.of(FitnessAppApplication.class);

    @Test
    void knowledgeUsesOnlyDeclaredLifecycleCurrentUserExperimentAndJobContracts() {
        ApplicationModule knowledge = modules.getModuleByName("knowledge").orElseThrow();

        assertThat(knowledge.getAllowedDependencies(modules).stream()
                .map(Object::toString)
                .map(value -> value.replace(" ", ""))
                .toList()).containsExactlyInAnyOrder("api::lifecycle", "api::journal-overview", "auth::current-user", "auth::personal-read", "nutrition::profile-read", "experiment::query-api", "experiment::api", "job");
        assertThat(knowledge.getDirectDependencies(modules).stream()
                .map(dependency -> dependency.getTargetModule().getIdentifier().toString())
                .distinct()
                .toList()).containsOnly("api", "auth", "experiment", "nutrition", "job");
        assertThat(modules.getModuleByName("experiment").orElseThrow().getDirectDependencies(modules).stream()
                .map(dependency -> dependency.getTargetModule().getIdentifier().toString()).toList())
                .doesNotContain("knowledge");
    }

    @Test
    void knowledgeExposesOnlyStableApiAndProjectionSpiInterfaces() {
        ApplicationModule knowledge = modules.getModuleByName("knowledge").orElseThrow();

        assertThat(knowledge.getNamedInterfaces().stream()
                .map(namedInterface -> namedInterface.getName())
                .toList()).contains("api", "projection-spi", "context-api");
        assertThat(knowledge.getNamedInterfaces().getByName("context-api").orElseThrow()
                .contains(UserContextQuery.class)).isTrue();
        assertThat(knowledge.getNamedInterfaces().getByName("context-api").orElseThrow()
                .contains(com.fit.fitnessapp.knowledge.context.PersonalContextQuery.class)).isTrue();
        assertThat(knowledge.getNamedInterfaces().getByName("personal-command-api").orElseThrow()
                .contains(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class)).isTrue();
        assertThat(knowledge.getNamedInterfaces().getByName("context-api").orElseThrow()
                .contains(com.fit.fitnessapp.knowledge.context.AnswerClaimUsage.class)).isTrue();
        assertThat(knowledge.getNamedInterfaces().getByName("context-api").orElseThrow()
                .contains(com.fit.fitnessapp.knowledge.context.AiHypothesisWriter.class)).isTrue();
        assertThat(modules.getModuleByName("experiment").orElseThrow().getNamedInterfaces().getByName("api").orElseThrow()
                .contains(com.fit.fitnessapp.experiment.api.ExperimentDraftSource.class)).isTrue();
        assertThat(modules.getModuleByName("api").orElseThrow().getNamedInterfaces().getByName("delivery").orElseThrow()
                .contains(com.fit.fitnessapp.api.delivery.OwnedMessageOutbox.class)).isTrue();
        assertThat(knowledge.getNamedInterfaces().getByName("api").orElseThrow()
                .contains(KnowledgeClaimChangedEvent.class)).isTrue();
    }

    @Test
    void completeModuleVerificationPasses() {
        modules.verify();
    }
}
