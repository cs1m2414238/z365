package com.z365.coreapi.questions;

import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

@Component
class RunnerClient {
    record Capabilities(String protocol, String runtime, boolean qualified, String qualificationId, Map<String,String> images) {}
    record RunRequest(String language, String image, String source, String input, int timeLimitMs, int memoryLimitMb) {}
    record RunResult(String verdict, String stdout, String image, String protocol) {}
    private final RestClient client;
    private final String token;
    private final boolean enabled;
    RunnerClient(Environment env) {
        this.enabled = env.getProperty("services.runner.enabled",Boolean.class,false);
        this.token = env.getProperty("services.runner.token", "");
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(12));
        this.client = RestClient.builder().baseUrl(env.getProperty("services.runner.url", "http://127.0.0.1:8081"))
            .requestFactory(factory).build();
    }
    Map<String,String> plan(Definition d) {
        if (!enabled || token.length() < 32) throw unavailable();
        try {
            Capabilities c = client.get().uri("/internal/capabilities").header("Authorization", "Bearer " + token)
                .retrieve().body(Capabilities.class);
            if (c == null || !c.qualified() || !"1".equals(c.protocol()) || !"runsc".equals(c.runtime()) || c.images() == null) throw unavailable();
            Map<String,String> context = new TreeMap<>();
            context.put("protocol", c.protocol()); context.put("runtime", c.runtime());
            context.put("qualificationId", c.qualificationId());
            for (String language : d.languages()) {
                String image = c.images().get(language);
                if (image == null || !image.matches("sha256:[a-f0-9]{64}")) throw unavailable();
                context.put("image:" + language, image);
            }
            return Map.copyOf(context);
        } catch (Exception error) { throw unavailable(); }
    }
    RunResult run(Definition d, String source, String language, String input, Map<String,String> context) {
        if (!enabled || token.length() < 32 || !"runsc".equals(context.get("runtime")) || !"1".equals(context.get("protocol"))) throw unavailable();
        String image = context.get("image:" + language);
        if (image == null) throw unavailable();
        try {
            RunResult result = client.post().uri("/internal/run").header("Authorization", "Bearer " + token)
                .body(new RunRequest(language, image, source, input, d.timeLimitMs(), d.memoryLimitMb()))
                .retrieve().body(RunResult.class);
            if (result == null || !image.equals(result.image()) || !"1".equals(result.protocol())
                    || result.stdout() == null || result.stdout().length() > 16384
                    || !Set.of("OK","COMPILE_ERROR","RUNTIME_ERROR","TIME_LIMIT","MEMORY_LIMIT","OUTPUT_LIMIT").contains(result.verdict()))
                throw unavailable();
            return result;
        } catch (Exception error) { throw unavailable(); }
    }
    static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The qualified isolated execution service is unavailable. No grade was assigned.");
    }
}
