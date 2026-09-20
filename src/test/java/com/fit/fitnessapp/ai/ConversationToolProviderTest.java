package com.fit.fitnessapp.ai;

import com.fit.fitnessapp.ai.adapter.out.SpringAiConversationAdapter;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;

class ConversationToolProviderTest {
    @Test void realSpringAiModelReturnsProposalWithoutExecutingCallbackOrMakingAnotherRequest() throws Exception {
        var request=new AtomicReference<String>();var count=new java.util.concurrent.atomic.AtomicInteger();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange->{
            request.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));count.incrementAndGet();
            byte[] body="""
                {"id":"fixture","object":"chat.completion","created":1,"model":"fixture","choices":[{"index":0,"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"provider-id","type":"function","function":{"name":"personal_create","arguments":"{\\"value\\":\\"вечером\\"}"}}]}}],"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);
            try(var output=exchange.getResponseBody()){output.write(body);}
        });server.start();
        try {
            var model=OpenAiChatModel.builder().options(OpenAiChatOptions.builder().baseUrl("http://127.0.0.1:"+server.getAddress().getPort())
                    .apiKey("fixture-key").model("fixture").maxRetries(0).timeout(Duration.ofSeconds(5)).toolChoice("none").build()).build();
            var adapter=new SpringAiConversationAdapter(model,()->{});
            var result=adapter.step("fixture","fixture",List.of(new ChatToolDefinition("personal_create","fixture","{\"type\":\"object\",\"properties\":{\"value\":{\"type\":\"string\"}}}")));
            assertThat(count).hasValue(1);assertThat(result.toolCalls()).containsExactly(new ChatToolProposal("personal_create","{\"value\":\"вечером\"}"));
            assertThat(ChatJson.MAPPER.readTree(request.get()).path("tool_choice").asString()).isEqualTo("auto");
            assertThat(ChatJson.MAPPER.readTree(request.get()).path("parallel_tool_calls").asBoolean()).isFalse();
        } finally {server.stop(0);}
    }
}
