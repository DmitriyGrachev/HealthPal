package com.fit.fitnessapp.ai;

import com.fit.fitnessapp.ai.application.port.out.AiModelPort;
import com.fit.fitnessapp.ai.domain.response.NutritionInsightResponse;
import com.fit.fitnessapp.exception.FeatureDisabledException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.ai.enabled", havingValue = "false")
public class DisabledAiConfig {
    @Bean({"geminiPort", "openRouterPort"})
    AiModelPort disabledAiModel() {
        return new AiModelPort() {
            public NutritionInsightResponse generate(String prompt) { throw new FeatureDisabledException("AI"); }
            public NutritionInsightResponse generate(String prompt, String model) { throw new FeatureDisabledException("AI"); }
        };
    }
}
