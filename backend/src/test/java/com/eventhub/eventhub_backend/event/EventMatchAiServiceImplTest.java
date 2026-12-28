package com.eventhub.eventhub_backend.event;

import com.eventhub.eventhub_backend.event.ai.GeminiClient;
import com.eventhub.eventhub_backend.event.dto.response.ExtractedPreferencesDto;
import com.eventhub.eventhub_backend.event.service.Impl.EventMatchAiServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventMatchAiServiceImplTest {

    private static final String PROMPT =
            "Find me a beginner-friendly tech event in Ho Chi Minh City this weekend, under 300k, good for networking.";

    @Mock
    private GeminiClient geminiClient;

    private EventMatchAiServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new EventMatchAiServiceImpl(java.util.List.of(geminiClient), new ObjectMapper(), (key, limit, window) -> true);
    }

    @Test
    @DisplayName("Có Gemini: dùng kết quả AI đã được kiểm tra hợp lệ")
    void usesGeminiWhenEnabled() {
        when(geminiClient.isEnabled()).thenReturn(true);
        when(geminiClient.generateJson(anyString(), eq(PROMPT))).thenReturn("""
                {"city":"TP.HCM","category":"Công nghệ","maxPrice":300000,
                 "startDate":"2026-12-05","endDate":"2026-12-06","timeRange":"Cuối tuần này",
                 "audienceLevel":"BEGINNER","goal":"networking",
                 "keywords":["tech","công nghệ","networking","người mới"]}
                """);

        ExtractedPreferencesDto prefs = service.parsePrompt(PROMPT);

        assertThat(prefs.getSource()).isEqualTo("AI");
        assertThat(prefs.getCity()).isEqualTo("TP.HCM");
        assertThat(prefs.getCategory()).isEqualTo("Công nghệ");
        assertThat(prefs.getMaxPrice()).isEqualByComparingTo(new BigDecimal("300000"));
        assertThat(prefs.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(prefs.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(prefs.getAudienceLevel()).isEqualTo("BEGINNER");
        assertThat(prefs.getKeywords()).contains("networking");
    }

    @Test
    @DisplayName("Giá trị ngoài danh sách cho phép từ AI bị loại bỏ")
    void dropsInvalidAiValues() {
        when(geminiClient.isEnabled()).thenReturn(true);
        when(geminiClient.generateJson(anyString(), anyString())).thenReturn("""
                {"city":"Paris","category":"Crypto","maxPrice":-5,"startDate":"tomorrow",
                 "audienceLevel":"EXPERT","keywords":null,"extra":"ignored"}
                """);

        ExtractedPreferencesDto prefs = service.parsePrompt("something");

        assertThat(prefs.getSource()).isEqualTo("AI");
        assertThat(prefs.getCity()).isNull();
        assertThat(prefs.getCategory()).isNull();
        assertThat(prefs.getMaxPrice()).isNull();
        assertThat(prefs.getStartDate()).isNull();
        assertThat(prefs.getAudienceLevel()).isNull();
        assertThat(prefs.getKeywords()).isEmpty();
    }

    @Test
    @DisplayName("Gemini lỗi/timeout: quay về bộ phân tích heuristic")
    void fallsBackWhenGeminiFails() {
        when(geminiClient.isEnabled()).thenReturn(true);
        when(geminiClient.generateJson(anyString(), anyString()))
                .thenThrow(new ResourceAccessException("timeout"));

        ExtractedPreferencesDto prefs = service.parsePrompt("Tìm concert âm nhạc ở Hà Nội cuối tuần này dưới 500k");

        assertThat(prefs.getSource()).isEqualTo("RULE_BASED");
        assertThat(prefs.getCity()).isEqualTo("Hà Nội");
        assertThat(prefs.getMaxPrice()).isEqualByComparingTo(new BigDecimal("500000"));
        assertThat(prefs.getStartDate()).isNotNull();
    }

    @Test
    @DisplayName("Gemini trả JSON hỏng: quay về bộ phân tích heuristic")
    void fallsBackOnMalformedJson() {
        when(geminiClient.isEnabled()).thenReturn(true);
        when(geminiClient.generateJson(anyString(), anyString())).thenReturn("not json");

        ExtractedPreferencesDto prefs = service.parsePrompt("show nhạc Đà Nẵng");

        assertThat(prefs.getSource()).isEqualTo("RULE_BASED");
        assertThat(prefs.getCity()).isEqualTo("Đà Nẵng");
    }

    @Test
    @DisplayName("Chưa cấu hình key: không gọi Gemini")
    void skipsGeminiWhenDisabled() {
        when(geminiClient.isEnabled()).thenReturn(false);

        ExtractedPreferencesDto prefs = service.parsePrompt("workshop thiết kế ở Hà Nội");

        assertThat(prefs.getSource()).isEqualTo("RULE_BASED");
        verify(geminiClient, never()).generateJson(anyString(), anyString());
    }

    @Test
    @DisplayName("Hết hạn mức gọi AI trong ngày: dùng luật, không gọi AI")
    void usesRulesWhenDailyModelLimitIsReached() {
        when(geminiClient.isEnabled()).thenReturn(true);
        EventMatchAiServiceImpl limited = new EventMatchAiServiceImpl(
                java.util.List.of(geminiClient), new ObjectMapper(), (key, limit, window) -> false);

        assertThat(limited.parsePrompt("workshop ở Hà Nội").getSource()).isEqualTo("RULE_BASED");
        verify(geminiClient, never()).generateJson(anyString(), anyString());
    }

    @Test
    @DisplayName("Claude lỗi thì thử Gemini; Claude chạy được thì không gọi Gemini")
    void triesClaudeFirstThenGemini() {
        com.eventhub.eventhub_backend.event.ai.PreferenceModelClient claude =
                org.mockito.Mockito.mock(com.eventhub.eventhub_backend.event.ai.PreferenceModelClient.class);
        EventMatchAiServiceImpl chain = new EventMatchAiServiceImpl(java.util.List.of(claude, geminiClient), new ObjectMapper(), (key, limit, window) -> true);
        when(claude.isEnabled()).thenReturn(true);
        when(claude.generateJson(anyString(), anyString()))
                .thenThrow(new IllegalStateException("Claude declined the request"))
                .thenReturn("{\"city\":\"Đà Nẵng\",\"keywords\":[\"nhạc\"]}");
        when(geminiClient.isEnabled()).thenReturn(true);
        when(geminiClient.generateJson(anyString(), anyString())).thenReturn("{\"city\":\"Hà Nội\"}");

        assertThat(chain.parsePrompt("show nhạc").getCity()).isEqualTo("Hà Nội");
        assertThat(chain.parsePrompt("show nhạc").getCity()).isEqualTo("Đà Nẵng");
        verify(geminiClient, org.mockito.Mockito.times(1)).generateJson(anyString(), anyString());
    }
}
