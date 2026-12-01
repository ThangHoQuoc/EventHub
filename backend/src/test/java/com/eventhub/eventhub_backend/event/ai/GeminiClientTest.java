package com.eventhub.eventhub_backend.event.ai;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiClientTest {

    @Test
    void sendsJsonModeRequestAndReturnsCandidateText() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com/v1beta");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeminiClient client = new GeminiClient(builder.build(), "test-key", "gemini-2.5-flash", 0);

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingBudget").value(0))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value("hello"))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"{\\"city\\":\\"TP.HCM\\"}"}]}}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.generateJson("system", "hello")).isEqualTo("{\"city\":\"TP.HCM\"}");
        server.verify();
    }

    @Test
    void isDisabledWithoutKey() {
        GeminiClient client = new GeminiClient(RestClient.builder().build(), "", "m", 0);
        assertThat(client.isEnabled()).isFalse();
    }
}
