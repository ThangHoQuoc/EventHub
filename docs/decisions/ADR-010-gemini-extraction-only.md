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
