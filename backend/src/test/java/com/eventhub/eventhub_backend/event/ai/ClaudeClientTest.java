package com.eventhub.eventhub_backend.event.ai;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.OutputConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Gọi SDK thật tới một server Messages API giả trên máy, để kiểm tra request gửi đi và cách đọc phản hồi. */
class ClaudeClientTest {

    private HttpServer server;
    private final AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
    private final AtomicReference<String> nextResponse = new AtomicReference<>();
    private ClaudeClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            lastRequest.set(new ObjectMapper().readTree(exchange.getRequestBody()));
            byte[] body = nextResponse.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        client = new ClaudeClient(AnthropicOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .maxRetries(0)
                .build(), "claude-opus-5-5", OutputConfig.Effort.LOW, 4096);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static String message(String stopReason, String text) {
        return """
                {"id":"msg_test","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"thinking","thinking":"","signature":"sig"},{"type":"text","text":%s}],
                 "stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":10,"output_tokens":20}}
                """.formatted(new ObjectMapper().valueToTree(text).toString(), stopReason);
    }

    @Test
    void sendsModelEffortAndSystemAndReturnsTheJsonObject() {
        nextResponse.set(message("end_turn", "```json\n{\"city\":\"TP.HCM\",\"keywords\":[\"tech\"]}\n```"));

        String json = client.generateJson("Bạn là bộ phân tích.", "tech ở Sài Gòn");

        assertThat(json).isEqualTo("{\"city\":\"TP.HCM\",\"keywords\":[\"tech\"]}");
        JsonNode sent = lastRequest.get();
        assertThat(sent.path("model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(sent.path("output_config").path("effort").asText()).isEqualTo("low");
        assertThat(sent.path("system").asText()).startsWith("Bạn là bộ phân tích.");
        assertThat(sent.path("messages").path(0).path("content").asText()).isEqualTo("tech ở Sài Gòn");
        assertThat(sent.has("thinking")).isFalse();
        assertThat(sent.has("temperature")).isFalse();
    }

    @Test
    void refusalAndTruncationAreErrorsSoTheCallerFallsBack() {
        nextResponse.set(message("refusal", ""));
        assertThatThrownBy(() -> client.generateJson("s", "u")).hasMessageContaining("declined");

        nextResponse.set(message("max_tokens", "{\"city\":"));
        assertThatThrownBy(() -> client.generateJson("s", "u")).hasMessageContaining("max_tokens");

        nextResponse.set(message("end_turn", "Xin lỗi, tôi không hiểu."));
        assertThatThrownBy(() -> client.generateJson("s", "u")).hasMessageContaining("no JSON");
    }

    @Test
    void disabledWithoutApiKey() {
        ClaudeClient noKey = new ClaudeClient("", "claude-opus-5-5", "low", 4096, 1000, "");
        assertThat(noKey.isEnabled()).isFalse();
        assertThatThrownBy(() -> noKey.generateJson("s", "u")).isInstanceOf(IllegalStateException.class);
    }
}
