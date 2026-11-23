# Bản đồ tài liệu EventHub

Tài liệu giúp người đọc tìm hiểu nghiệp vụ, kiến trúc, API và lần theo source của EventHub. Bắt đầu từ README gốc để xem tổng quan hiện tại; các biên bản và giáo trình bên dưới có ngày khảo sát riêng, cần đối chiếu với source khi dùng cho phiên bản mới.

## Định hướng dự án

- [Tổng quan](project/project-overview.md), [phạm vi và use case](project/scope-and-use-cases.md).
- [Kiểm kê source và tài liệu cũ](project/survey.md), [biên bản kiểm chứng](project/verification.md).
- [Thuật ngữ nghiệp vụ và kỹ thuật](project/glossary.md).

## Tham chiếu nghiệp vụ và kỹ thuật

| Cần hiểu | Tài liệu |
|---|---|
| Người dùng mua vé như thế nào | [Domain](domain/domain-overview.md), [quy tắc](domain/business-rules.md), [vòng đời](domain/lifecycle-and-state-transitions.md) |
| Ứng dụng được tổ chức ra sao | [Context](architecture/system-context.md), [kiến trúc](architecture/architecture-overview.md), [module index](architecture/module-index.md), [luồng lớn](architecture/major-flows.md) |
| Client gọi backend | [API overview](api/api-overview.md), [catalog](api/endpoint-catalog.md), [DTO contracts](api/dto-contracts.md), [lỗi/quy ước](api/conventions-and-error-handling.md) |
| Lưu dữ liệu và tránh sai lệch | [Database](data/database-design.md), [quan hệ](data/entity-relationships.md), [transaction](data/transaction-and-data-integrity.md) |
| Ai được phép làm gì | [Security model](security/security-model.md) |
| Chạy và vận hành | [Local](development/local-setup.md), [lệnh/test](development/commands-and-testing.md), [deployment](development/deployment-and-operations.md) |
| Cần phát triển gì tiếp | [Hiện trạng](roadmap/current-state-and-gaps.md), [các phase đề xuất](roadmap/development-phases.md) |

## Học qua source và các quyết định thiết kế

- [Giáo trình](learning/README.md), [lộ trình](learning/learning-path.md), [checklist từng module](learning/modules/README.md).
- [Cách sửa và render hình](assets/diagrams/README.md).
- ADR mới: [ADR-003: tồn kho trong working tree](decisions/ADR-003-current-inventory-semantics.md), [ADR-004: kiến trúc hiện tại](decisions/ADR-004-layered-backend.md).

## Cách đọc độ tin cậy

**ĐÃ XÁC MINH** là bằng chứng source/config/test cụ thể; không đồng nghĩa đã chạy production. **SUY LUẬN** là phân tích từ code cần kiểm chứng thêm. **KHOẢNG THIẾU** là chưa có implementation hoặc chưa đủ bằng chứng. **ĐỀ XUẤT** là thay đổi tương lai chưa được quyết định.

Tài liệu lịch sử được giữ ở `EVENTHUB_PROJECT_MASTER_DOC.md`, `GIT_WORKFLOW_GUIDE.md`, `FRONTEND_UI_SPEC.md` và ADR-001/002. Danh mục chi tiết các trang giao diện frontend nằm tại [FRONTEND_PAGE_CATALOG.md](FRONTEND_PAGE_CATALOG.md). Các mục tiêu trong master doc, bao gồm phase Kafka, không đồng nghĩa đã được triển khai. Xem [bảng mâu thuẫn tại thời điểm khảo sát](roadmap/current-state-and-gaps.md).
