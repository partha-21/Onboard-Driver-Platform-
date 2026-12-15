package com.ridex.onboarding.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ridex.onboarding.support.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static com.ridex.onboarding.support.TestData.NOW;
import static org.junit.jupiter.api.Assertions.*;

class OpenAiCompatibleAiAdapterTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final OpenAiCompatibleAiAdapter adapter = new OpenAiCompatibleAiAdapter(
            mapper, "https://router.requesty.ai/v1", "test-key", "openai/gpt-4o-mini",
            Duration.ofSeconds(5), new CircuitBreaker(3, Duration.ofMinutes(1), new TestClock(NOW)));

    @Test
    void buildsOpenAiCompatibleChatCompletionsPayload() throws Exception {
        String body = adapter.requestBody("Be concise", "What is my status?");
        JsonNode root = mapper.readTree(body);
        assertEquals("openai/gpt-4o-mini", root.path("model").asText());
        assertEquals("system", root.path("messages").get(0).path("role").asText());
        assertEquals("Be concise", root.path("messages").get(0).path("content").asText());
        assertEquals("user", root.path("messages").get(1).path("role").asText());
        assertEquals("What is my status?", root.path("messages").get(1).path("content").asText());
    }

    @Test
    void extractsAssistantChoiceContentAndHandlesMalformedResponses() {
        String ok = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Your docs are under review.\"}}]}";
        assertEquals(Optional.of("Your docs are under review."), adapter.extractText(ok));
        assertEquals(Optional.empty(), adapter.extractText("{\"choices\":[]}"));
        assertEquals(Optional.empty(), adapter.extractText("not-json"));
    }
}
