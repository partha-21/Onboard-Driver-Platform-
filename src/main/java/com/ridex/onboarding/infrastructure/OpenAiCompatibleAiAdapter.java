package com.ridex.onboarding.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ridex.onboarding.application.ai.AiAssistantPort;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * OpenAI-compatible Chat Completions adapter (used for Requesty router https://router.requesty.ai/v1).
 * Includes connect/request timeouts, one retry on 429/5xx/IO errors, and a circuit breaker.
 * Prompts, responses, and credentials are never logged.
 */
public class OpenAiCompatibleAiAdapter implements AiAssistantPort {
    private static final System.Logger LOG = System.getLogger(OpenAiCompatibleAiAdapter.class.getName());
    private static final int MAX_ATTEMPTS = 2;

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final URI endpoint;
    private final String apiKey;
    private final String model;
    private final Duration requestTimeout;
    private final CircuitBreaker breaker;

    public OpenAiCompatibleAiAdapter(ObjectMapper mapper, String baseUrl, String apiKey, String model,
                                     Duration requestTimeout, CircuitBreaker breaker) {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.mapper = mapper;
        String cleanBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.endpoint = URI.create(cleanBase + "/chat/completions");
        this.apiKey = apiKey;
        this.model = model;
        this.requestTimeout = requestTimeout;
        this.breaker = breaker;
    }

    @Override
    public Optional<String> complete(String systemInstruction, String userContent) {
        if (!breaker.allowRequest()) return Optional.empty();
        String body = requestBody(systemInstruction, userContent);

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder(endpoint)
                        .timeout(requestTimeout)
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 200) {
                    Optional<String> text = extractText(response.body());
                    if (text.isPresent()) {
                        breaker.recordSuccess();
                        return text;
                    }
                    break;
                }
                if (status != 429 && status < 500) {
                    LOG.log(System.Logger.Level.WARNING, "AI request rejected with status {0}", status);
                    break;
                }
                LOG.log(System.Logger.Level.WARNING, "AI request failed with status {0} (attempt {1})", status, attempt);
            } catch (IOException e) {
                LOG.log(System.Logger.Level.WARNING, "AI request I/O failure (attempt {0}): {1}", attempt, e.getClass().getSimpleName());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        breaker.recordFailure();
        return Optional.empty();
    }

    String requestBody(String system, String user) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.put("max_tokens", 400);
        ArrayNode messages = root.putArray("messages");
        messages.addObject().put("role", "system").put("content", system);
        messages.addObject().put("role", "user").put("content", user);
        return root.toString();
    }

    Optional<String> extractText(String json) {
        try {
            JsonNode choices = mapper.readTree(json).path("choices");
            if (!choices.isArray() || choices.isEmpty()) return Optional.empty();
            String content = choices.get(0).path("message").path("content").asText("");
            return content.isBlank() ? Optional.empty() : Optional.of(content);
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
