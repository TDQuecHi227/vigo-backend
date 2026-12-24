# ViGo API (Backend)

Dịch vụ API và đồng bộ thời gian thực cho nền tảng **ViGo – Du Lịch Thông Minh: Quản Lý Lịch Trình Nhóm và Đề Xuất Ẩm Thực**.

- **Production API:** https://vigo-backend.onrender.com
- **Health Check:** https://vigo-backend.onrender.com/api/health
- **Ứng dụng web:** https://vigo-project.vercel.app/

---

## Tính năng chính

- **Xác thực & Tài khoản:** Đăng ký, đăng nhập bằng email/mật khẩu hoặc Google OAuth2, xác minh email, quên/đổi mật khẩu, quản lý phiên đa thiết bị với JWT và Refresh Token.
- **Quản lý chuyến đi & Nhóm:** Tạo chuyến đi riêng tư, mời thành viên qua email hoặc liên kết (tối đa 15 thành viên/chuyến), phân quyền 3 vai trò (`Organizer`, `Member`, `Viewer`) và vai trò quản trị hệ thống (`Admin`).
- **Lịch trình cộng tác & Đồng bộ thời gian thực:** Quản lý hoạt động theo từng ngày, sắp xếp/chuyển ngày linh hoạt và đẩy cập nhật tức thời qua Server-Sent Events (SSE).
- **Bản đồ & Đề xuất ẩm thực:** Tìm kiếm địa điểm, tính toán lộ trình qua Goong Maps API v2 và gợi ý quán ăn theo khoảng cách, khung giờ bữa ăn tại 34 tỉnh thành.
- **Tương tác nhóm:** Bình luận và mở cuộc bình chọn địa điểm gắn trực tiếp với từng hoạt động trong lịch trình.
- **Chi phí & Đối soát công nợ:** Ghi nhận chi tiêu bằng số nguyên VND, tự động chia đều, tính số dư ròng, tối ưu hóa giao dịch chuyển khoản và xác nhận thanh toán hai chiều.
- **Thư viện lịch trình mẫu & Album ảnh:** Tìm kiếm, lọc và nhân bản lịch trình mẫu; tải lên, xem và quản lý ảnh chuyến đi qua Cloudinary (tối đa 10 MB/ảnh).
- **Thông báo, Nhật ký & Kiểm duyệt:** Hộp thư thông báo sự kiện, nhật ký hoạt động chuyến đi và xử lý báo cáo vi phạm cho quản trị viên.

---

## Yêu cầu hệ thống

- **Java 21** (đã kèm Maven Wrapper).
- **MongoDB** (MongoDB Atlas hoặc cục bộ).
- Tài khoản dịch vụ ngoài: **Goong Maps API**, **Cloudinary**, **Google OAuth2**, **Gmail SMTP**.
- **Docker** *(tùy chọn)* để chạy bằng container.

---

## Cài đặt & Khởi chạy

### 1. Tải mã nguồn & cấu hình môi trường

```bash
git clone https://github.com/TDQuecHi227/vigo-backend.git
cd vigo-backend
```

Sao chép tệp mẫu `.env.example` thành `.env` và điền thông tin tương ứng:

```powershell
# Windows PowerShell
Copy-Item .env.example .env
```

```bash
# Linux / macOS
cp .env.example .env
```

| Biến môi trường | Ý nghĩa |
|---|---|
| `PORT` | Cổng chạy dịch vụ (mặc định `8080`) |
| `MONGODB_URI`, `MONGODB_DATABASE` | Chuỗi kết nối và tên cơ sở dữ liệu MongoDB |
| `JWT_SECRET`, `JWT_ACCESS_EXPIRATION` | Khóa ký JWT (tối thiểu 32 byte) và thời hạn access token (ms) |
| `GOOGLE_LOGIN_ENABLED`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_FRONTEND_ORIGIN` | Cấu hình đăng nhập Google OAuth2 |
| `ALLOWED_ORIGINS` | Danh sách origin frontend được phép truy cập |
| `TRIP_INVITATION_ACCEPT_PAGE_URL`, `MAIL_ENABLED` | Liên kết chấp nhận lời mời và bật/tắt gửi email mời |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAIL_SMTP_AUTH`, `MAIL_STARTTLS` | Cấu hình Gmail SMTP (sử dụng App Password) |
| `AUTH_EMAIL_ENABLED`, `AUTH_VERIFY_EMAIL_URL`, `AUTH_RESET_PASSWORD_URL` | Bật/tắt và URL cho email xác minh, đặt lại mật khẩu |
| `GOONG_ENABLED`, `GOONG_API_KEY`, `GOONG_BASE_URL` | Cấu hình dịch vụ bản đồ & địa điểm Goong Maps |
| `CLOUDINARY_ENABLED`, `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`, `CLOUDINARY_UPLOAD_FOLDER` | Cấu hình lưu trữ ảnh Cloudinary |

> Không commit tệp `.env` hoặc bất kỳ khóa bí mật nào lên kho mã nguồn.

### 2. Khởi chạy bằng Maven Wrapper

```powershell
# Windows PowerShell
.\mvnw.cmd spring-boot:run
```

```bash
# Linux / macOS
./mvnw spring-boot:run
```

### 3. Khởi chạy bằng Docker

```bash
docker build -t vigo-backend .
docker run --rm -p 8080:8080 --env-file .env vigo-backend
```

### 4. Kiểm tra trạng thái dịch vụ

Gửi yêu cầu `GET` hoặc `HEAD` tới `http://localhost:8080/api/health`. Phản hồi khi dịch vụ sẵn sàng:

```json
{"status":"UP","service":"vigo-backend"}
```

---

## Kiểm thử & Triển khai

```bash
# Chạy kiểm thử và đóng gói
./mvnw -B -ntp clean verify          # Windows: .\mvnw.cmd -B -ntp clean verify
```

Dịch vụ production được triển khai tự động trên **Render** dưới dạng Docker container (profile `prod`, cổng `8080`) và được giám sát liên tục qua endpoint `/api/health`.

---

## Nhóm thực hiện & Bản quyền

- **Sinh viên thực hiện:** Trần Đào Quốc Huy (23110230) – Cao Nguyễn Anh Vũ (23110367)
- **Giảng viên hướng dẫn:** ThS. Vũ Đình Bảo

© 2026 ViGo. Dự án Tiểu luận chuyên ngành – Khoa Công nghệ Thông tin, Trường Đại học Công nghệ Kỹ thuật TP. Hồ Chí Minh (HCMUTE).
