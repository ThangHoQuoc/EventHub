# ADR-010: Gemini chỉ trích xuất sở thích, backend tự xếp hạng

## Trạng thái

Đã triển khai cho EventMatch (gợi ý sự kiện bằng câu tự nhiên).

## Bối cảnh

Người dùng gõ một câu kiểu "cuối tuần này ở Sài Gòn có workshop thiết kế nào dưới 300k". Có thể để LLM chọn luôn sự kiện, nhưng khi đó kết quả không giải thích được, không test được, phụ thuộc hoàn toàn vào nhà cung cấp, và có thể gợi ý sự kiện không tồn tại hoặc đã hết vé.

## Quyết định

- Gemini chỉ làm một việc: biến câu tự nhiên thành JSON sở thích có cấu trúc (thể loại, khu vực, khoảng thời gian, ngân sách…). JSON này được kiểm tra và chuẩn hóa ở backend trước khi dùng.
- Việc lọc và xếp hạng sự kiện nằm hoàn toàn ở backend, theo luật rõ ràng trên dữ liệu thật (sự kiện đang mở bán, còn vé).
- Gọi Gemini có timeout (`GEMINI_TIMEOUT_MS`, mặc định 8 giây). Gemini lỗi, quá giờ, trả JSON sai, hoặc không có `GEMINI_API_KEY` thì dùng bộ phân tích theo luật (rule-based) thay thế.

## Hệ quả

- Tính năng vẫn chạy khi không có khóa API hoặc khi Gemini gặp sự cố, chỉ kém thông minh hơn.
- Kết quả xếp hạng giải thích được và có unit test, vì không phụ thuộc đầu ra ngẫu nhiên của LLM.
- LLM không bao giờ gợi ý sự kiện không có trong DB.
- Đổi nhà cung cấp LLM chỉ ảnh hưởng một lớp client nhỏ.

## Cập nhật 2026-12-01: thêm Claude

EventMatch thử lần lượt các model qua interface `PreferenceModelClient`:

1. **Claude** (`ClaudeClient`, SDK Java chính thức `com.anthropic:anthropic-java`): bật khi có `ANTHROPIC_API_KEY`.
   - Model mặc định `claude-opus-5-5`, chạy effort `low` vì đây là việc rút trích ngắn.
   - Timeout 20 giây, thử lại tối đa 1 lần.
2. **Gemini** (`GeminiClient`): bật khi có `GEMINI_API_KEY`.
3. **Bộ phân tích theo luật**: luôn có.

Nguyên tắc của ADR này giữ nguyên: model chỉ trích xuất. Đầu ra của model nào cũng đi qua cùng một bước kiểm tra (danh sách thành phố/thể loại cho phép, ngày hợp lệ, giá không âm). Backend vẫn tự xếp hạng sự kiện.

Các trường hợp chuyển sang phương án kế tiếp, không làm hỏng request:
- Claude từ chối (`stop_reason: refusal`).
- Câu trả lời bị cắt (`max_tokens`).
- Câu trả lời không có JSON.
- Lỗi mạng hoặc HTTP.

