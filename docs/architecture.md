# Kiến trúc backend ViGo

ViGo sử dụng Client–Server Architecture kết hợp Layered Architecture và triển
khai backend theo hướng Modular Monolith. Tài liệu mô tả cấu trúc đích và quy tắc
triển khai; source hiện tại mới là bộ khung, chưa có nghiệp vụ.

## Client–Server và triển khai

```mermaid
flowchart LR
    client["Client: React + TypeScript"]
    subgraph server["Server: một ứng dụng Spring Boot"]
        controller["Controller + DTO"]
        service["Service theo module"]
        repository["Repository theo module"]
        integration["Adapter tích hợp"]
        sse["SSE"]
        controller --> service
        service --> repository
        service --> integration
        service --> sse
    end
    client -->|HTTPS / REST| controller
    sse -->|Sự kiện| client
    repository --> mongodb[(MongoDB Atlas)]
    integration --> external["Maps / Email / Object Storage"]
```

Frontend và backend triển khai độc lập. Backend có một class khởi động
`com.vigo_be.VigoBeApplication`, một `pom.xml` và một artifact chạy chung.
Các module trong `modules/` là package Java trong cùng tiến trình.

## Tầng bên trong module

| Tầng | Trách nhiệm |
| --- | --- |
| `controller` | Nhận HTTP request, validate DTO, lấy principal và trả response |
| `service` | Điều phối use case, kiểm tra quyền và quy tắc nghiệp vụ |
| `repository` | Truy vấn/cập nhật MongoDB cho dữ liệu thuộc module |
| `model` | Model lưu trữ và các cấu trúc embedded |
| `dto` | Request, response và hợp đồng dữ liệu được công khai có chủ đích |

Luồng chính: Controller → Service → Repository → MongoDB.
Controller không gọi Repository trực tiếp; Repository không phụ thuộc Controller
hoặc Service. Module chỉ tạo các tầng có trách nhiệm thực tế cần xử lý.

## Quyền sở hữu dữ liệu

| Module | Collection / trách nhiệm |
| --- | --- |
| `auth` | `auth_sessions`; đăng ký, đăng nhập, refresh, logout, khôi phục mật khẩu |
| `user` | `users`; hồ sơ, trạng thái và vai trò hệ thống |
| `trip` | `trips`, `trip_members`; chuyến đi, lời mời, thành viên, quyền và lưu lịch trình |
| `itinerary` | Use case thêm/sửa/sắp xếp ngày, hoạt động; gọi API nghiệp vụ của `trip` |
| `place` | `places`; tìm kiếm, gợi ý và chuẩn hóa dữ liệu địa điểm |
| `finance` | `expenses`, `settlements`; chia tiền, tính số dư và xác nhận công nợ |
| `interaction` | `comments`, `votes`; bình luận và bình chọn theo hoạt động |
| `notification` | `notifications`; thông báo người dùng |
| `audit` | `activity_logs`; ghi nhận và truy vấn nhật ký theo quyền |
| `moderation` | `reports`; tiếp nhận, xử lý báo cáo vi phạm |
| `template` | `itinerary_templates`; quản lý, đề xuất và áp dụng mẫu |
| `photo` | `trip_photos`; metadata ảnh, liên kết hoạt động và quyền truy cập |

## Ranh giới và phụ thuộc

- Module A chỉ gọi module B qua API nghiệp vụ được công khai trong Service và
  DTO hợp đồng. A không truy cập Repository hay Model lưu trữ nội bộ của B.
- Không tạo phụ thuộc vòng giữa các module. Nếu hai module cần gọi nhau, chọn
  một chiều điều phối hoặc tách hợp đồng sự kiện dùng chung trước khi triển khai.
- Ví dụ: `itinerary.service` gọi `trip.service` để cập nhật lịch trình và kiểm tra
  quyền qua `trip.access`; `trip` không gọi ngược `itinerary`.
- `auth` quản lý phiên và điều phối xác thực; đọc/tạo tài khoản qua API của `user`,
  không truy cập `UserRepository` trực tiếp từ module `auth`.
- Module phát sinh thao tác quan trọng gọi API ghi log của `audit`; `audit` lưu
  actor/action/entity được truyền vào và không gọi ngược module phát sinh.
- `common` chỉ chứa DTO, kiểu và ngoại lệ thực sự dùng chung, không chứa nghiệp
  vụ riêng hoặc phụ thuộc vào module và infrastructure.
- `infrastructure.security` chứa cơ chế xác thực HTTP và principal. Khi filter cần
  tra tài khoản hoặc phiên, chỉ dùng API của Service liên quan. Luật Organizer/
  Member/Viewer thuộc `trip.access`.
- Thành phần kỹ thuật mà Service cần gọi phải giữ độc lập với HTTP filter:
  chẳng hạn phần ký/kiểm tra JWT trong `infrastructure.security.token` không gọi
  ngược `auth`. Filter có thể gọi `auth.service`, và `auth.service` chỉ dùng
  phần token độc lập, tránh vòng phụ thuộc ở cấp class.
- `infrastructure.integration` chứa adapter gọi dịch vụ ngoài. Module xử lý
  nghiệp vụ trước khi gọi adapter; adapter không thực thi luật chuyến đi.
- `infrastructure.config` lắp ghép cấu hình và thành phần dùng chung.

Các quy tắc hiện cần được kiểm soát bằng code review; cấu trúc package chưa tự
ngăn Java import chéo module.

## Quy ước dữ liệu và cộng tác

- `Invitation`, `ItineraryDay`, `ItineraryItem` thuộc
  `modules.trip.model.embedded`, được lưu trong document `trips`.
- `itinerary` không có Repository/Model lưu trữ riêng; API cập nhật có điều kiện
  đối với `trips` thuộc module `trip`.
- `shares` là embedded model của khoản chi; `options`, `ballots` là embedded
  model của bình chọn. Không tự tách chúng thành collection mới.
- `photo` quản lý quyền, metadata và liên kết `tripId`/`itemId`;
  `infrastructure.integration.storage` xử lý tệp ảnh và URL truy cập.
- Service kiểm tra quyền truy cập cho REST và SSE. Chỉ gửi sự kiện sau khi dữ
  liệu đã được lưu thành công; SSE không thay thế cơ chế chống ghi đè đồng thời.
- Tiền VND dùng số nguyên; việc xác nhận settlement cần chống xử lý lặp.
- Các ràng buộc tối đa 15 thành viên, một vote mở/hoạt động, một phiếu có hiệu lực
  và sao chép mẫu độc lập được thực thi ở Service cùng thao tác DB phù hợp.

## Test

- Unit test nghiệp vụ đặt theo module trong `src/test/java/com/vigo_be/modules`.
- Test adapter, xác thực và SSE đặt trong `infrastructure` tương ứng.
- Integration test nên tập trung vào quyền truy cập, cập nhật đồng thời, dữ liệu
  tài chính và tương tác thực tế với database.
- Giữ `VigoBeApplicationTests` tại package gốc; `support` chứa fixture và tiện ích
  kiểm thử dùng chung.
