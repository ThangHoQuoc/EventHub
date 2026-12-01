package com.eventhub.eventhub_backend.event.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.stream.Collectors;

/**
 * Gọi Claude qua SDK Java chính thức của Anthropic (Messages API) để rút trích sở thích EventMatch.
 * Chỉ bật khi có {@code eventhub.ai.claude.api-key} (biến môi trường {@code ANTHROPIC_API_KEY}).
 *
 * <p>Việc này nhỏ (đọc một câu, trả một JSON ngắn) nên mặc định chạy effort {@code low} để nhanh và rẻ.
 * Model, effort, timeout chỉnh được qua cấu hình.
 */
@Slf4j
@Component
@Order(1)
public class ClaudeClient implements PreferenceModelClient {

    private final AnthropicClient client;
    private final String model;
    private final OutputConfig.Effort effort;
    private final long maxTokens;

    @Autowired
    public ClaudeClient(@Value("${eventhub.ai.claude.api-key:}") String apiKey,
                        @Value("${eventhub.ai.claude.model:claude-opus-5-5}") String model,
                        @Value("${eventhub.ai.claude.effort:low}") String effort,
                        @Value("${eventhub.ai.claude.max-tokens:4096}") long maxTokens,
                        @Value("${eventhub.ai.claude.timeout-ms:20000}") long timeoutMs,
                        @Value("${eventhub.ai.claude.base-url:}") String baseUrl) {
        this(buildClient(apiKey, timeoutMs, baseUrl), model, OutputConfig.Effort.of(effort), maxTokens);
    }

    /** Dùng trong test: truyền client đã trỏ sẵn tới server giả. */
    ClaudeClient(AnthropicClient client, String model, OutputConfig.Effort effort, long maxTokens) {
        this.client = client;
        this.model = model;
        this.effort = effort;
        this.maxTokens = maxTokens;
    }

    private static AnthropicClient buildClient(String apiKey, long timeoutMs, String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            return null;
        }
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(Duration.ofMillis(timeoutMs))
                // Người dùng đang chờ kết quả tìm kiếm: thử lại tối đa 1 lần rồi chuyển sang phương án dự phòng.
                .maxRetries(1);
        if (baseUrl != null && !baseUrl.isBlank()) {
            builder.baseUrl(baseUrl);
        }
        return builder.build();
    }

    @Override
    public String name() {
        return "Claude";
    }

    @Override
    public boolean isEnabled() {
        return client != null;
    }

    @Override
    public String generateJson(String systemInstruction, String userText) {
        if (!isEnabled()) {
            throw new IllegalStateException("Anthropic API key is not configured");
        }

        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(systemInstruction + "\n\nChỉ trả về đúng một JSON object, không kèm chữ nào khác, không bọc trong ```.")
                .outputConfig(OutputConfig.builder().effort(effort).build())
                .addUserMessage(userText)
                .build();

        Message response = client.messages().create(params);

        StopReason stopReason = response.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stopReason)) {
            throw new IllegalStateException("Claude declined the request");
        }
        if (StopReason.MAX_TOKENS.equals(stopReason)) {
            throw new IllegalStateException("Claude response was cut off at max_tokens");
        }

        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(textBlock -> textBlock.text())
                .collect(Collectors.joining());
        String json = extractJsonObject(text);
        if (json == null) {
            throw new IllegalStateException("Claude returned no JSON object");
        }
        return json;
    }

    /** Lấy JSON object từ câu trả lời, phòng khi model vẫn bọc trong ``` hoặc thêm chữ quanh JSON. */
    static String extractJsonObject(String text) {
        if (text == null) {
            return null;
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        return start >= 0 && end > start ? text.substring(start, end + 1) : null;
    }
}
