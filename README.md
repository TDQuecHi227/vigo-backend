# ViGo Backend

Hướng dẫn mới về xác minh email, quên/đổi mật khẩu và cấu hình Gmail SMTP:
[AUTH-ACCOUNT.md](AUTH-ACCOUNT.md).

Backend Java Spring Boot cho nền tảng lập kế hoạch chuyến đi cộng tác ViGo.
Kiến trúc: **Client–Server + Layered Architecture + Modular Monolith**.

Module Place dùng Goong Maps để tìm điểm đến/địa điểm và resolve ID nội bộ.
Bật bằng `GOONG_ENABLED=true` và cấu hình `GOONG_API_KEY` (cùng `GOONG_BASE_URL`) trong môi trường chạy;
tham khảo [.env.example](.env.example).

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

Test hiện nằm trong `src/test/java/com/vigo_be/modules` và `infrastructure`;
`modules/auth/AuthWebTestSupport` chứa cấu hình kiểm thử web dùng chung cho auth.

## Ba phần của kiến trúc

- **Client–Server:** frontend React là client riêng, gọi REST API và nhận sự kiện
  SSE từ backend. Repository này chứa phần server.
- **Layered Architecture:** mỗi module nhận request qua Controller, xử lý nghiệp
  vụ trong Service và truy cập MongoDB qua Repository. DTO định nghĩa dữ liệu
  trao đổi; Model biểu diễn dữ liệu nghiệp vụ/lưu trữ.
- **Modular Monolith:** các module có trách nhiệm và quyền sở hữu dữ liệu riêng,
  cùng chạy trong một ứng dụng Spring Boot, một Maven project và một bản triển
  khai backend. Các module gọi nhau trong tiến trình qua API nghiệp vụ của Service.

Luồng đăng nhập, cách đọc code và test thủ công xem
[docs/google-login.md](docs/google-login.md).

## Trạng thái

Đã tạo model MongoDB theo khung module của dự án và triển khai đăng nhập Google,
JWT, refresh token, đăng nhập nhiều thiết bị và logout trong `modules/auth`.
Đã có đăng ký/đăng nhập email và mật khẩu Vigo; xem [hướng dẫn Postman](docs/email-password-login.md).
`User` và `UserRepository` thuộc `modules/user`; cấu hình Security, CORS, MongoDB
thuộc `infrastructure/config`.
Ranh giới module hiện được quy định bằng tài liệu và quy ước package, chưa có
công cụ kiểm tra kiến trúc tự động.

Có kiểm thử auth, API, luồng Google giả lập, BSON mapping và điều kiện cập nhật MongoDB,
chạy bằng `./mvnw test` (Windows: `.\mvnw.cmd test`). Test không cần tài khoản Google
hoặc MongoDB thật. Hướng dẫn đăng nhập và test thủ công: [docs/google-login.md](docs/google-login.md).

Các file `.gitkeep` chỉ giữ khung thư mục trống trong Git, không tham gia chạy ứng dụng.
Chỉ giữ chúng ở thư mục chưa có file; thư mục đã có source/test không cần `.gitkeep`.
12 collection đã có model với các field trong tài liệu. `ItineraryTemplate` và
`TripPhoto` hiện chỉ là khung có `_id`; cần bổ sung schema trước khi triển khai
nghiệp vụ cho hai collection này.

## Quy ước model MongoDB

- Model nằm trong `modules/<module>/model`; cấu trúc nhúng nằm trong `model/embedded`.
  `TripMember` thuộc module `trip`; `Expense` và `Settlement` thuộc `finance`;
  `Comment` và `Vote` thuộc `interaction`.
- `ObjectId` giữ nguyên kiểu BSON; `Instant` ánh xạ sang BSON Date theo UTC.
  Các field tiền dùng `BigDecimal` lưu thành BSON Decimal128 để giữ độ chính xác.
  Thứ tự, mức giá và số lượt báo cáo dùng `Integer`; tọa độ, rating và ratio dùng `Double`.
- Tài liệu chưa xác định mảng hay object cho cấu trúc nhúng. Model tạm dùng `List`
  cho `invitations`, `itineraryDays`, `items`, `shares`, `options`, `ballots`.
  Cần xác nhận lựa chọn này khi chốt schema.
- `entityId`, `targetId` dùng `Object` để giữ cả `ObjectId` và `String`;
  `openingHours` dùng `Object` cho dữ liệu linh hoạt từ nhà cung cấp.
- Giữ `String` cho role/status/type vì chưa có danh sách enum chính thức.
  Chưa áp đặt required, giá trị mặc định, tự sinh ID nhúng hoặc tự cập nhật timestamp.
  Giữ nguyên `Settlement.createAt`, `confirmAt` và không thêm `TripMember.status`.
- Đã khai báo unique index cho `users.email` và cặp
  `places.externalPlaceId` + `provider`. Annotation chỉ mô tả index;
  cần tạo index qua migration hoặc bật cơ chế tạo index của Spring Data khi triển khai.
