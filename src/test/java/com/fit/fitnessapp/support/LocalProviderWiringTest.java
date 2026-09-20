package com.fit.fitnessapp.support;

import com.fit.fitnessapp.ai.AiClientConfig;
import com.fit.fitnessapp.memory.infrastructure.config.MemoryConfig;
import com.fit.fitnessapp.telegram.infrastructure.config.TelegramBotConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class LocalProviderWiringTest {
    @Test void readyChatCreatesOnlyItsModelAndEgressIsCheckedBeforeCallingIt() {
        var model=org.mockito.Mockito.mock(org.springframework.ai.chat.model.ChatModel.class);
        var adapter=new com.fit.fitnessapp.ai.adapter.out.SpringAiConversationAdapter(model,()->{throw new IllegalStateException("egress denied");});
        org.assertj.core.api.Assertions.assertThatThrownBy(()->adapter.generate("system","private context")).hasMessage("egress denied");
        org.mockito.Mockito.verifyNoInteractions(model);
        new ApplicationContextRunner().withUserConfiguration(com.fit.fitnessapp.ai.ConversationAiConfiguration.class)
                .withBean(com.fit.fitnessapp.api.SensitiveAiEgressGuard.class,()->()->{throw new AssertionError("no network");})
                .withPropertyValues("app.chat.enabled=true","app.chat.provider=openrouter","app.chat.model=test-model",
                        "app.chat.api-key=fixture-key-not-real","app.ai.allow-sensitive-external-egress=true")
                .run(context->{
                    assertThat(context).hasNotFailed().hasSingleBean(org.springframework.ai.chat.model.ChatModel.class);
                    assertThat(context).hasBean("conversationChatModel").doesNotHaveBean("googleChatClient");
                    assertThat(context.getBean(com.fit.fitnessapp.api.ChatCapabilityQuery.class).capability().state()).isEqualTo("READY");
                });
    }
    @Test void chatIsExplicitAndMissingCredentialsDoNotBreakManualUse() {
        var runner=new ApplicationContextRunner()
                .withUserConfiguration(com.fit.fitnessapp.ai.ConversationAiConfiguration.class)
                .withBean(com.fit.fitnessapp.api.SensitiveAiEgressGuard.class,()->()->{throw new AssertionError("no network");});
        runner.run(context->{
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(com.fit.fitnessapp.api.ChatCapabilityQuery.class).capability().state()).isEqualTo("DISABLED");
            assertThat(context).doesNotHaveBean(org.springframework.ai.chat.model.ChatModel.class);
        });
        runner.withPropertyValues("app.chat.enabled=true").run(context->{
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(com.fit.fitnessapp.api.ChatCapabilityQuery.class).capability().state()).isEqualTo("MISCONFIGURED");
            assertThat(context).doesNotHaveBean(org.springframework.ai.chat.model.ChatModel.class);
        });
    }
    @Test
    void disabledProvidersNeedNeitherCredentialsNorModelBeans() {
        new ApplicationContextRunner()
                .withPropertyValues("app.ai.enabled=false", "app.memory.embeddings-enabled=false", "telegram.bot.enabled=false")
                .withUserConfiguration(AiClientConfig.class, MemoryConfig.class, TelegramBotConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("openRouterChatClient")
                            .doesNotHaveBean("googleChatClient").doesNotHaveBean("vectorStore")
                            .doesNotHaveBean("telegramClient");
                });
    }
}
