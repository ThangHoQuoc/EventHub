package com.eventhub.eventhub_backend.event.ai;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client tối giản gọi Gemini API (generateContent) qua RestClient, không thêm dependency mới.
 * Chỉ bật khi cấu hình eventhub.ai.gemini.api-key (biến môi trường GEMINI_API_KEY).
 */
@Slf4j
@Component
@Order(2)
public class GeminiClient implements PreferenceModelClient {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;
    private final int thinkingBudget;

    @Autowired
    public GeminiClient(RestClient.Builder builder,
                        @Value("${eventhub.ai.gemini.api-key:}") String apiKey,
                        @Value("${eventhub.ai.gemini.model:gemini-2.5-flash}") String model,
                        @Value("${eventhub.ai.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
                        @Value("${eventhub.ai.gemini.timeout-ms:8000}") int timeoutMs,
                        @Value("${eventhub.ai.gemini.thinking-budget:0}") int thinkingBudget) {
        this(builder.baseUrl(baseUrl).requestFactory(requestFactory(timeoutMs)).build(), apiKey, model, thinkingBudget);
    }

    private static SimpleClientHttpRequestFactory requestFactory(int timeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        return factory;
    }

    /** Dùng trong test: truyền RestClient đã cấu hình sẵn (ví dụ gắn MockRestServiceServer). */
    GeminiClient(RestClient restClient, String apiKey, String model, int thinkingBudget) {
        this.restClient = restClient;
        this.apiKey = apiKey;
        this.model = model;
        this.thinkingBudget = thinkingBudget;
    }

    @Override
    public String name() {
        return "Gemini";
    }

    @Override
    public boolean isEnabled() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * Gọi Gemini ở chế độ JSON mode và trả về chuỗi JSON của candidate đầu tiên.
     *
     * @throws IllegalStateException khi chưa cấu hình key hoặc Gemini không trả nội dung.
     * @throws org.springframework.web.client.RestClientException khi lỗi mạng/HTTP/timeout.
     */
    @Override
    public String generateJson(String systemInstruction, String userText) {
        if (!isEnabled()) {
            throw new IllegalStateException("Gemini API key is not configured");
        }

        Map<String, Object> generationConfig = new HashMap<>();
        generationConfig.put("temperature", 0);
        generationConfig.put("responseMimeType", "application/json");
        // thinking-budget = -1 để bỏ qua tham số (dùng cho model không hỗ trợ tắt thinking)
        if (thinkingBudget >= 0) {
            generationConfig.put("thinkingConfig", Map.of("thinkingBudget", thinkingBudget));
        }

        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userText)))),
                "generationConfig", generationConfig
        );

        JsonNode response = restClient.post()
                .uri("/models/{model}:generateContent", model)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        JsonNode text = response == null ? null
                : response.path("candidates").path(0).path("content").path("parts").path(0).path("text");
        if (text == null || text.isMissingNode() || text.asText().isBlank()) {
            throw new IllegalStateException("Gemini returned no content");
        }
        return text.asText();
    }
}
