package com.eventhub.eventhub_backend.event.ai;

/**
 * Một model ngôn ngữ dùng để rút trích sở thích tìm kiếm của EventMatch thành JSON.
 * Backend vẫn tự xếp hạng sự kiện (ADR-001); model chỉ đọc câu của người dùng.
 *
 * <p>Các bean được thử theo thứ tự {@code @Order}: Claude trước, Gemini sau. Bean nào chưa có key thì bỏ qua;
 * gọi lỗi thì chuyển sang bean kế tiếp, cuối cùng là bộ phân tích theo luật.
 */
public interface PreferenceModelClient {

    /** Tên hiển thị trong log, ví dụ "Claude", "Gemini". */
    String name();

    boolean isEnabled();

    /**
     * Trả về chuỗi JSON object theo hướng dẫn hệ thống.
     *
     * @throws RuntimeException khi chưa cấu hình, lỗi mạng/HTTP, hoặc model không trả nội dung dùng được.
     */
    String generateJson(String systemInstruction, String userText);
}
