# ViGo Backend

Backend Java Spring Boot cho nền tảng lập kế hoạch chuyến đi cộng tác ViGo.
Kiến trúc: **Client–Server + Layered Architecture + Modular Monolith**.

## Cấu trúc

```text
src/main/java/com/vigo_be/
├── VigoBeApplication.java
├── common/
│   ├── dto/
│   └── exception/
├── infrastructure/
│   ├── config/
│   ├── security/
│   ├── sse/
│   └── integration/
│       ├── maps/
│       ├── mail/
│       └── storage/
└── modules/
    ├── auth/
    ├── user/
    ├── trip/
    │   ├── controller/
    │   ├── service/
    │   ├── repository/
    │   ├── model/
    │   │   └── embedded/
    │   ├── dto/
    │   └── access/
    ├── itinerary/
    ├── place/
    ├── finance/
    ├── interaction/
    ├── notification/
    ├── audit/
    ├── moderation/
    ├── template/
    └── photo/
```

Các module được chuẩn bị các tầng `controller`, `service`, `repository`, `model`,
`dto`. `itinerary` có `controller`, `service`, `dto`, sử dụng API nghiệp vụ của
`trip` vì lịch trình nằm trong document `trips`. `audit` có `service`,
`repository`, `model`; chưa chuẩn bị endpoint ghi/sửa nhật ký từ client.

Test được nhóm tương ứng trong `src/test/java/com/vigo_be/modules`,
`infrastructure`, `common`; `support` chứa tiện ích kiểm thử dùng chung.

## Ba phần của kiến trúc

- **Client–Server:** frontend React là client riêng, gọi REST API và nhận sự kiện
  SSE từ backend. Repository này chứa phần server.
- **Layered Architecture:** mỗi module nhận request qua Controller, xử lý nghiệp
  vụ trong Service và truy cập MongoDB qua Repository. DTO định nghĩa dữ liệu
  trao đổi; Model biểu diễn dữ liệu nghiệp vụ/lưu trữ.
- **Modular Monolith:** các module có trách nhiệm và quyền sở hữu dữ liệu riêng,
  cùng chạy trong một ứng dụng Spring Boot, một Maven project và một bản triển
  khai backend. Các module gọi nhau trong tiến trình qua API nghiệp vụ của Service.

Chi tiết ranh giới module, sơ đồ luồng và quy ước dữ liệu xem
[docs/architecture.md](docs/architecture.md).

## Trạng thái

Đây là bộ khung tổ chức source code. Các package mới chưa triển khai nghiệp vụ;
SecurityConfig và CorsConfig hiện có vẫn là class rỗng.
Ranh giới module hiện được quy định bằng tài liệu và quy ước package, chưa có
công cụ kiểm tra kiến trúc tự động.

Chưa có test thực thi ở giai đoạn bộ khung. Đã bỏ test `contextLoads()` mặc định;
giữ cấu trúc và dependency test để bổ sung kiểm thử khi triển khai nghiệp vụ.

Các file `.gitkeep` giúp Git lưu thư mục trống; có thể bỏ khi đã có source code.
Schema `itinerary_templates`, `trip_photos` và các điểm chưa thống nhất trong
tài liệu database cần được chốt trước khi tạo model chính thức.
