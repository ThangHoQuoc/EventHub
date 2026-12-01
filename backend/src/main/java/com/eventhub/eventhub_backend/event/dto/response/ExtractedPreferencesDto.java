package com.eventhub.eventhub_backend.event.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class ExtractedPreferencesDto {

    String city;
    String category;
    BigDecimal maxPrice;
    String timeRange;
    String rawPrompt;

    // Các trường mới (thêm vào, không đổi trường cũ nên frontend hiện tại vẫn đọc được)
    /** Khoảng ngày cụ thể (theo giờ Việt Nam), null nếu người dùng không nêu thời gian. */
    LocalDate startDate;
    LocalDate endDate;
    /** BEGINNER | INTERMEDIATE | ADVANCED, null nếu không nêu. */
    String audienceLevel;
    /** Mục tiêu tham gia, ví dụ "networking", "học kỹ năng". */
    String goal;
    /** Từ khóa (vi + en) để khớp với tiêu đề/mô tả sự kiện. */
    List<String> keywords;
    /** "AI" khi Gemini phân tích, "RULE_BASED" khi dùng bộ phân tích dự phòng. */
    String source;
}
