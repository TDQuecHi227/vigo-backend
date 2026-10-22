# ViGo — Kiến trúc hệ thống

> Cập nhật: 22/10/2026. Tổng hợp kiến trúc dự kiến theo SOW v2.1 và hai sơ đồ được cung cấp; hiện trạng repository được ghi riêng ở mục 6. Không xác nhận các thành phần dự kiến đã hoạt động.

## 1. Nguồn và cách sử dụng

- **SOW:** `C:/Users/Admin/Downloads/project_charter_and_statement_of_work.md`, v2.1, hiệu lực 25/08/2026; trọng tâm §3.
- **CLASS:** `E:/TLCN/Class Diagram.drawio.png`; **DB:** `E:/TLCN/DataBase Diagram.drawio.png`. Đã đối chiếu cả dữ liệu draw.io nhúng trong PNG trong phiên phân tích.
- Người dùng đã xác nhận **ưu tiên SOW v2.1**: 15 người/chuyến đi, lịch trình mẫu và album ảnh. Hai sơ đồ chưa phản ánh đầy đủ phiên bản này.
- Yêu cầu và ràng buộc nghiệp vụ tra [requirement.md](requirement.md). Chỉ đọc phần liên quan khi làm việc sau này; hỏi trước khi chốt chi tiết còn thiếu.

## 2. Kiến trúc tổng thể dự kiến

Kiến trúc Client–Server tách giao diện, nghiệp vụ, dữ liệu và dịch vụ tích hợp. Frontend gửi thao tác qua REST API; Backend đẩy cập nhật về client bằng SSE một chiều.

```mermaid
flowchart LR
    UI["Web React / TypeScript"] -->|REST HTTPS| API["Spring Boot API"]
    API -->|SSE| UI
    API --> DB["MongoDB Atlas"]
    API --> FILES["Cloud Object Storage"]
    UI --> MAP["Google Maps JavaScript API"]
```

Sơ đồ thể hiện các kết nối chính theo SOW. Places API, Routes API và email là các tích hợp bổ sung; vị trí gọi chi tiết, endpoint và hợp đồng tích hợp chưa được đặc tả.

| Thành phần | Công nghệ theo nguồn | Trách nhiệm |
| --- | --- | --- |
| Web | ReactJS, TypeScript, Vite, Zustand, Tailwind CSS, dnd-kit | Giao diện responsive, quản lý trạng thái, thao tác lịch trình/kéo thả, hiển thị bản đồ/ảnh và nhận SSE |
| Backend | Java Spring Boot, Spring Security, Spring Data MongoDB | REST, xác thực/phân quyền, nghiệp vụ, truy cập dữ liệu và phát sự kiện |
| Dữ liệu | MongoDB | Kết hợp document nhúng và tham chiếu; lưu metadata ảnh, không lưu tệp ảnh |
| Bản đồ/địa điểm | Google Maps JavaScript API, Places API, Routes API | Hiển thị bản đồ, thông tin địa điểm, tuyến đường/khoảng cách/thời gian di chuyển |
| Tệp ảnh | Cloud Object Storage, chưa chọn nhà cung cấp | Lưu tệp ảnh, cung cấp truy cập được bảo vệ theo quyền |
| Email | Chưa chọn nhà cung cấp | Tích hợp email theo nhu cầu nghiệp vụ, gồm lời mời |

Backend tổ chức theo **Controller → Service → Repository**: tiếp nhận yêu cầu, xử lý nghiệp vụ và truy cập MongoDB. Đây là cấu trúc trách nhiệm trong SOW, chưa xác lập cây package hay danh sách lớp triển khai.

## 3. Mô hình dữ liệu

SOW §3.1.3 xác định **14 collection**. DB hiện mô tả 12 collection nền; hai collection mẫu/ảnh được bổ sung trong SOW v2.1.

| Collection | Vai trò và cấu trúc được nguồn mô tả |
| --- | --- |
| `users` | Hồ sơ, email, mật khẩu hash, phương thức xác thực, trạng thái, vai trò hệ thống; DB đánh dấu email duy nhất |
| `auth_sessions` | Tham chiếu `userId`; `refreshTokenHash`, thời điểm hết hạn, thu hồi và tạo phiên |
| `trips` | Tên, điểm đến, ngày đi/về, ngân sách; nhúng lời mời và `itineraryDays` chứa các hoạt động |
| `trip_members` | Tham chiếu `userId`, `tripId`; vai trò/thời điểm tham gia. SOW còn nêu trạng thái và thời điểm rời nhóm mà DB chưa mô tả |
| `places` | Dữ liệu địa điểm và định danh bên cung cấp; DB đánh dấu khóa kết hợp `provider` + `externalPlaceId` |
| `expenses` | Chuyến đi, người trả, giá trị, phương pháp chia; nhúng `shares` gồm thành viên, số tiền và tỷ lệ |
| `settlements` | Chuyến đi, thành viên gửi/nhận, số tiền, trạng thái và thời điểm xác nhận |
| `comments` | Tham chiếu chuyến đi, hoạt động, thành viên; nội dung và thời điểm |
| `votes` | Tham chiếu `tripId`, `itemId`; trạng thái/hết hạn; nhúng lựa chọn địa điểm và phiếu bầu |
| `notifications` | Người nhận, chuyến đi, loại, nội dung, trạng thái đã đọc và thời điểm |
| `activity_logs` | Người thao tác, hành động, loại/định danh đối tượng, mô tả và thời điểm |
| `reports` | Người báo cáo/xử lý, loại/đối tượng, nội dung, trạng thái và thời điểm |
| `itinerary_templates` | Mẫu do Admin quản lý; có điểm đến, thời lượng, ngân sách và lịch trình; schema chi tiết chưa có trong sơ đồ |
| `trip_photos` | Metadata ảnh, liên kết `tripId`/`itemId` và tệp lưu ngoài MongoDB; schema chi tiết chưa có trong sơ đồ |

### Các quan hệ nghiệp vụ chính

- `User` tham gia `Trip` qua `TripMember`; vai trò chuyến đi tách khỏi vai trò hệ thống.
- `Trip` có lời mời và ngày lịch trình; mỗi ngày có hoạt động. Hoạt động liên kết địa điểm, bình luận và phiên bình chọn.
- `VoteSession` có `VoteOption` và `VoteRecord`; các lớp này được biểu diễn trong collection `votes`, không cần mỗi lớp một collection.
- `Expense` có `ExpenseShare`; `Settlement` mô tả thanh toán từ thành viên gửi đến thành viên nhận. Số dư được tính động từ chi phí và đối soát đã xác nhận.
- Ảnh thuộc chuyến đi/hoạt động; mẫu tạo dữ liệu chuyến đi độc lập. Quan hệ và schema chi tiết của hai nhóm này còn chờ xác nhận.

### Enum từ CLASS để tham chiếu

| Nhóm | Giá trị được mô tả |
| --- | --- |
| Vai trò hệ thống/chuyến đi | `ADMIN/USER`; `ORGANIZER/MEMBER/VIEWER` |
| Xác thực/tài khoản | `LOCAL/GOOGLE`; `ACTIVE/LOCKED` |
| Lời mời | Loại `EMAIL/LINK`; trạng thái `ACTIVE/EXPIRED/REVOKED/CONSUMED` |
| Bình chọn/chia tiền | `OPEN/CLOSED`; `EQUAL/CUSTOM` |
| Đối soát | `PENDING_CONFIRMATION/CONFIRMED/REJECTED` |
| Báo cáo | Loại `USER_REPORT/DATA_INCIDENT`; trạng thái `PENDING/PROCESSING/RESOLVED`; đối tượng `USER/TRIP/COMMENT/EXPENSE` |

Các enum phản ánh sơ đồ được cung cấp; không phải hợp đồng API đã được chốt cho mọi chức năng v2.1.

## 4. Luồng xử lý và tính toàn vẹn

| Luồng | Hành vi theo SOW |
| --- | --- |
| Cập nhật cộng tác | Backend xác thực, kiểm tra quyền và dữ liệu; cập nhật nguyên tử/có điều kiện, kiểm tra phiên bản; chỉ phát SSE sau khi lưu thành công |
| Mất kết nối SSE | Giải phóng tài nguyên kết nối ngắt; client tự reconnect và tải lại trạng thái hiện tại |
| Kéo địa điểm vào hoạt động | Kiểm tra phiên mở, tạo phiên khi chưa có hoặc thêm lựa chọn chưa tồn tại; bảo vệ ràng buộc một phiên mở và một phiếu có hiệu lực/thành viên |
| Tạo chuyến đi từ mẫu | Sao chép ngày, hoạt động và dữ liệu địa điểm theo SOW; tạo định danh độc lập, không làm thay đổi mẫu gốc |
| Tài chính | Lưu VND dạng số nguyên, kiểm tra tổng phân bổ; tính công nợ động; thanh toán chỉ tác động sau xác nhận của bên nhận, chống xác nhận trùng |
| Ảnh | Kiểm tra quyền chuyến đi/hoạt động, MIME thực và dung lượng; lưu tệp ngoài DB, metadata trong DB; kiểm soát quyền xem/tải |

Cơ chế khóa, version field, transaction nhiều document, idempotency, payload SSE và xử lý lỗi giữa DB–Object Storage chưa được chọn cụ thể. Không mặc định rằng yêu cầu toàn vẹn đã được bảo đảm bởi một công nghệ khi chưa có thiết kế và kiểm chứng.

## 5. Bảo mật và triển khai dự kiến

- Spring Security kết hợp JWT/refresh token, RBAC và quyền tài nguyên cho REST/SSE; chuyến đi mặc định riêng tư. Danh sách endpoint công khai của luồng xác thực còn cần làm rõ.
- Hash mật khẩu bằng Argon2id hoặc bcrypt; hash refresh token trước lưu, luân chuyển/thu hồi phiên; rate limit đăng nhập/khôi phục mật khẩu; không log thông tin xác thực.
- HTTPS/TLS, CORS chặt, validate đầu vào; kiểm tra MIME thực/dung lượng và URL ảnh được bảo vệ hoặc ký tạm thời.
- Audit thao tác quan trọng, bảo vệ log; backup/phục hồi MongoDB và tệp ảnh phải nhất quán.

| Thành phần | Đích triển khai theo SOW |
| --- | --- |
| Frontend | Vercel, tích hợp CI/CD từ Git |
| Backend | Đóng gói Docker, chạy trên Render |
| MongoDB | MongoDB Atlas |
| Ảnh | Cloud Object Storage, chưa chọn nhà cung cấp |

Secrets/API key được cấp qua biến môi trường; giám sát quota và chi phí dịch vụ, vòng đời SSE và lỗi ứng dụng. Phần này mô tả yêu cầu kiến trúc, không cấu hình pipeline hoặc triển khai trong lần viết tài liệu.

## 6. Hiện trạng repository đã kiểm tra

Đối chiếu ngày 22/10/2026, tách khỏi kiến trúc dự kiến bên trên:

- [pom.xml](../pom.xml): Java 21, Spring Boot 4.1.1; có MVC, MongoDB, Security, OAuth2 Client, Validation, JJWT 0.12.6 và Lombok; dùng Maven Wrapper.
- Mã ứng dụng tại `src/main/java/com/vigo_be/`; hiện có entry point và hai lớp cấu hình. Chưa thấy controller/service/repository nghiệp vụ trong danh sách source hiện tại.
- [SecurityConfig.java](../src/main/java/com/vigo_be/config/SecurityConfig.java) và [CorsConfig.java](../src/main/java/com/vigo_be/config/CorsConfig.java) là lớp rỗng, chưa định nghĩa cấu hình tùy chỉnh.
- [application.properties](../src/main/resources/application.properties) chọn profile `dev`, context path `/api`; có file cấu hình riêng cho `dev`/`prod`.
- [Dockerfile](../Dockerfile) rỗng; chưa định nghĩa quy trình build container.
- Có test `VigoBeApplicationTests`. Chưa chạy test hoặc xác minh kết nối hạ tầng trong phạm vi tài liệu này.
- Theo [AGENTS.md](../AGENTS.md), các biến môi trường được mô tả ở `.env.example`; repository chưa tự động nạp `.env`. Khi làm tính năng liên quan cần kiểm tra lại cấu hình thực tế.

## 7. Điểm thiết kế chưa chốt

| Chủ đề | Điều cần làm rõ trước khi triển khai |
| --- | --- |
| Độ lệch phiên bản | CLASS ghi `1..10` thành viên; DB có 12 collection, thiếu mẫu/ảnh; CLASS thiếu mô hình mẫu/ảnh và phiên xác thực. Hướng ưu tiên SOW v2.1 đã được xác nhận, sơ đồ chưa được sửa |
| Định danh vote | CLASS gắn `VoteRecord` với `TripMember`, DB dùng `ballots.userId`; chưa chọn chuẩn tham chiếu |
| Dữ liệu nhúng | DB dùng `{…}` cho nhóm lời mời, ngày/hoạt động, lựa chọn/phiếu, phần chia; cần đặc tả rõ object/array và kiểu dữ liệu cụ thể |
| Tên/thuộc tính | Khác `expiredAt/expiresAt`, `createdAt/createAt`, `confirmedAt/confirmAt`; DB có `title` hoạt động mà CLASS thiếu; có ô `provider` lặp ở comments/votes/settlements; chưa xác nhận chuẩn schema |
| Mẫu/địa điểm | Chưa có schema chi tiết và cách sao chép/tái sử dụng `places` để đáp ứng yêu cầu độc lập |
| Đồng thời/SSE | Chưa chốt cách bảo vệ giới hạn thành viên/phiên vote, xử lý xung đột, transaction/idempotency, xác thực kết nối, payload và vòng đời kết nối |
| Tích hợp/ảnh | Chưa chọn email/Object Storage, chiến lược cache theo điều khoản Google, đồng bộ metadata–tệp khi lỗi, xóa/lưu giữ và thu hồi quyền |
| Hợp đồng API | Chưa có endpoint, request/response, lỗi, phân trang hoặc ma trận quyền chi tiết; không tự suy ra từ sơ đồ |

Các câu hỏi về quyền, nghiệp vụ, ngân sách và ngưỡng vận hành tra [requirement.md, mục 8](requirement.md#8-điểm-cần-hỏi-trước-khi-quyết-định). Tài liệu này không tạo task, kế hoạch triển khai hoặc quyết định thay cho các nội dung chưa rõ.
