package com.z365.coreapi.questions;

import com.sun.net.httpserver.HttpServer;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;

class QuestionDraftAssistantTest {
    @Test void draftsAreRealProviderResultsAndAlwaysRequireTheNormalPublishingWorkflow() throws Exception {
        JsonMapper json=JsonMapper.builder().build();
        HttpServer provider=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        AtomicReference<String> requestBody=new AtomicReference<>();
        provider.createContext("/chat/completions",exchange->{
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] body=json.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",Map.of("content",json.writeValueAsString(QuestionWorkflowTest.definition()))))));
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,body.length);
            exchange.getResponseBody().write(body);exchange.close();
        });
        provider.start();
        try(var factory=Validation.buildDefaultValidatorFactory()){
            var environment=new MockEnvironment().withProperty("z365.questions.ai.url","http://127.0.0.1:"+provider.getAddress().getPort()+"/chat/completions")
                .withProperty("z365.questions.ai.key","test-only-provider-key").withProperty("z365.questions.ai.model","test-model");
            var assistant=new QuestionDraftAssistant(environment,json,factory.getValidator());
            assertThat(assistant.available()).isTrue();
            var definition=assistant.draft("Create a cache-reading exercise.");
            assertThat(definition.aiAssisted()).isTrue();
            assertThat(definition.type()).isEqualTo(QuestionModel.Type.COMPREHENSION);
            assertThat(requestBody.get()).contains("Create a cache-reading exercise.").doesNotContain("PRIVATE_ACCEPTED_ALIAS","test-only-provider-key");
        }finally{provider.stop(0);}
    }
    @Test void missingProviderConfigurationDoesNotGenerateAFakeDraft(){
        try(var factory=Validation.buildDefaultValidatorFactory()){
            var assistant=new QuestionDraftAssistant(new MockEnvironment(),JsonMapper.builder().build(),factory.getValidator());
            assertThat(assistant.available()).isFalse();
            assertThatThrownBy(()->assistant.draft("brief")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        }
    }
}
