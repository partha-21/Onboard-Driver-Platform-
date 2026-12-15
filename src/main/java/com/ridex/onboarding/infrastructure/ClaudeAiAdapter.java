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
 * Anthropic Messages API adapter with the resilience a vendor call needs: connect and request timeouts,
 * one retry on 429/5xx/IO errors, and a circuit breaker. Any failure returns empty so callers fall back
 * to rules. Prompts and responses are never logged (they can contain driver data).
 */
public class ClaudeAiAdapter implements AiAssistantPort {
    private static final System.Logger LOG = System.getLogger(ClaudeAiAdapter.class.getName());
    private static final URI ENDPOINT = URI.create("https://api.anthropic.com/v1/messages");
    private static final int MAX_ATTEMPTS = 2;

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;
    private final Duration requestTimeout;
    private final CircuitBreaker breaker;

    public ClaudeAiAdapter(ObjectMapper mapper, String apiKey, String model,
                           Duration requestTimeout, CircuitBreaker breaker) {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.mapper = mapper;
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
                HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                        .timeout(requestTimeout)
                        .header("content-type", "application/json")
                        .header("x-api-key", apiKey)
                        .header("anthropic-version", "2023-06-01")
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
                    break;                                   // 200 but unusable body: retrying will not help
                }
                if (status != 429 && status < 500) {
                    LOG.log(System.Logger.Level.WARNING, "AI request rejected with status {0}", status);
                    break;                                   // client error: do not retry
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
        root.put("system", system);
        ArrayNode messages = root.putArray("messages");
        messages.addObject().put("role", "user").put("content", user);
        return root.toString();
    }

    Optional<String> extractText(String json) {
        try {
            JsonNode content = mapper.readTree(json).path("content");
            StringBuilder sb = new StringBuilder();
            for (JsonNode block : content) {
                if ("text".equals(block.path("type").asText())) sb.append(block.path("text").asText());
            }
            return sb.length() == 0 ? Optional.empty() : Optional.of(sb.toString());
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
