package com.fit.fitnessapp.ai;
import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.ai.adapter.out.*;
import com.fit.fitnessapp.api.*;
import org.springframework.ai.openai.*;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import java.time.Duration;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(ConversationProperties.class)
public class ConversationAiConfiguration {
    public static boolean ready(Environment env){
        return env.getProperty("app.chat.enabled",Boolean.class,false)
            && env.getProperty("app.ai.allow-sensitive-external-egress",Boolean.class,false)
            && "openrouter".equals(env.getProperty("app.chat.provider","openrouter"))
            && !env.getProperty("app.chat.model","").isBlank() && !env.getProperty("app.chat.api-key","").isBlank();
    }
    public static class Ready implements Condition {
        public boolean matches(ConditionContext context,AnnotatedTypeMetadata metadata){return ready(context.getEnvironment());}
    }
    public static class Disabled implements Condition {
        public boolean matches(ConditionContext context,AnnotatedTypeMetadata metadata){return !ready(context.getEnvironment());}
    }
    @Bean public ChatCapabilityQuery chatCapability(ConversationProperties p,Environment env){
        return ()->new ChatCapabilityQuery.Capability(!p.enabled()?"DISABLED":!p.configured()?"MISCONFIGURED":ready(env)?"READY":"DISABLED",
                p.enabled()?"CLOUD":"DISABLED",p.provider(),p.model());
    }
    @Bean("conversationChatModel") @Conditional(Ready.class)
    public ChatModel conversationChatModel(ConversationProperties p){
        return OpenAiChatModel.builder().options(OpenAiChatOptions.builder().baseUrl("https://openrouter.ai/api/v1")
                .apiKey(p.apiKey()).model(p.model()).maxRetries(0).timeout(Duration.ofSeconds(25)).maxCompletionTokens(2000)
                .toolChoice("none").build())
                .httpClientBuilderCustomizer(builder->builder.timeout(com.openai.core.Timeout.builder()
                        .connect(Duration.ofSeconds(5)).read(Duration.ofSeconds(25)).write(Duration.ofSeconds(25)).request(Duration.ofSeconds(25)).build()))
                .build();
    }
    @Bean @Conditional(Ready.class)
    public ConversationModelPort conversationModel(@Qualifier("conversationChatModel") ChatModel model,SensitiveAiEgressGuard egress){
        return new SpringAiConversationAdapter(model,egress);
    }
    @Bean @Conditional(Disabled.class)
    public ConversationModelPort disabledConversationModel(){return new DisabledConversationModelAdapter();}
}
