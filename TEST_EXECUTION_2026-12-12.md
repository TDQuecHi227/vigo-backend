# Biên bản kiểm thử ngày 12/12/2026

Tài liệu này ghi lại những kiểm thử đã chạy trên nhánh `develop`. Mật khẩu, JWT và URL chứa thông tin xác thực không được lưu trong tài liệu.

## Môi trường

- Backend: `http://localhost:8080/api`, kết nối MongoDB môi trường dev.
- Frontend: `http://localhost:5173/`, Vite proxy `/api` tới backend.
- Tích hợp bên ngoài đã được gọi: Goong Places và Cloudinary.
- Các lệnh API thủ công được gọi từ PowerShell bằng `Invoke-RestMethod`; upload ảnh và kết nối SSE dùng .NET `HttpClient`.

## Kiểm thử tự động

### Backend

Sau khi bổ sung unit test, đã chạy `mvn '-Dmaven.repo.local=.maven-repository' test`: thành công, **32 test, 0 lỗi, 0 test bỏ qua**, qua 9 lớp:

| Lớp test | Số test | Báo cáo |
|---|---:|---|
| `ActivityLogServiceTest` | 2 | `target/surefire-reports/TEST-com.vigo_be.modules.audit.service.ActivityLogServiceTest.xml` |
| `ReportServiceTest` | 3 | `target/surefire-reports/TEST-com.vigo_be.modules.moderation.service.ReportServiceTest.xml` |
| `NotificationServiceTest` | 3 | `target/surefire-reports/TEST-com.vigo_be.modules.notification.service.NotificationServiceTest.xml` |
| `AdminUserServiceTest` | 2 | `target/surefire-reports/TEST-com.vigo_be.modules.user.service.AdminUserServiceTest.xml` |
| `FinanceSplitCalculatorTest` | 5 | `target/surefire-reports/TEST-com.vigo_be.modules.finance.service.FinanceSplitCalculatorTest.xml` |
| `ItineraryScheduleTest` | 7 | `target/surefire-reports/TEST-com.vigo_be.modules.itinerary.service.ItineraryScheduleTest.xml` |
| `TripMemberServiceTest` | 3 | `target/surefire-reports/TEST-com.vigo_be.modules.trip.service.TripMemberServiceTest.xml` |
| `AccountSecurityServiceTest` | 4 | `target/surefire-reports/TEST-com.vigo_be.modules.auth.service.AccountSecurityServiceTest.xml` |
| `JwtServiceTest` | 3 | `target/surefire-reports/TEST-com.vigo_be.modules.auth.service.JwtServiceTest.xml` |

Ba lớp mới kiểm tra phép chia chi phí/số dư và phần dư, lịch trình theo múi giờ Việt Nam/qua nửa đêm/trùng giờ, cùng quyền Member/Organizer khi rời chuyến hoặc đổi vai trò. Các test này dùng Mockito hoặc gọi logic thuần, không ghi vào MongoDB.

Quy tắc ignore `/src/test/` đã được gỡ khỏi `.gitignore`, để Git nhận các test hiện có và test mới.

Có thể mở các file XML hoặc file `.txt` cùng tên trong `target/surefire-reports` để xem kết quả Surefire. Thư mục này còn có báo cáo cũ từ những lần chạy trước; chỉ bốn báo cáo trên có thời gian cập nhật của lần chạy 12/12/2026.

### Frontend

Đã chạy trong thư mục frontend:

- `npm test`: lệnh kết thúc thành công nhưng tìm thấy **0 test case**.
- `npm run build`: thành công; Vite cảnh báo một bundle JavaScript lớn hơn ngưỡng 500 kB.
- `npm run lint`: thành công.

Vì chưa có test case frontend, kết quả build/lint không chứng minh các thao tác UI hoạt động đúng trên trình duyệt.

## Kiểm thử API thủ công

| Phần | Thao tác đã thực hiện | Kết quả quan sát |
|---|---|---|
| Đăng nhập | `POST /auth/login` bằng Organizer và Admin; tiếp theo gọi `GET /auth/me`, `GET /trips`, `GET /notifications/unread-count`, rồi logout | Các request thành công |
| RBAC admin | Admin gọi `GET /admin/users?page=0&size=1`; Organizer gọi cùng endpoint | Admin `200`; Organizer `403` |
| Chặn người không thuộc chuyến | Tài khoản không phải thành viên gọi API đọc chuyến và activity log | `403` |
| Chuyến đi | Tạo chuyến thử, đọc lại chuyến và lịch trình hai ngày; sau đó xóa chuyến và đọc lại | Tạo/đọc thành công; sau khi xóa, đọc lại `404` |
| Tuyến đường | Đọc tuyến của ngày không có địa điểm | Request thành công, trả tuyến rỗng. Đây **không** phải kiểm thử Goong Directions thật |
| Tài chính | Đọc expenses, balances và settlements của chuyến thử | Cả ba request thành công |
| Goong Places | `GET /places/search` với truy vấn địa điểm tại Hà Nội | Request thành công, có một kết quả |
| Mẫu lịch trình | Đọc danh sách mẫu công khai | Request thành công |
| Bình luận | Đọc danh sách; tạo bình luận tạm; xóa theo version; đọc lại | Tạo/xóa thành công; bình luận thử không còn trong danh sách |
| Bình chọn | Đọc danh sách votes của một hoạt động | Request thành công; chưa tạo hoặc bỏ phiếu |
| SSE | Mở `GET /trips/{tripId}/events` với `Accept: text/event-stream` và JWT Organizer | `200`, content type `text/event-stream` |
| Album ảnh | Đọc ảnh; upload PNG thử lên Cloudinary; đọc thấy ảnh; xóa ảnh; đọc lại | Upload `201`; xóa `204`; ảnh thử đã được dọn khỏi danh sách |
| Frontend/API proxy | Mở trang Vite và gọi thử đường dẫn `/api/itinerary-templates...` qua proxy | Cả trang và proxy trả `200` |

Các chuyến đi, bình luận và ảnh được tạo để thử đã được xóa. Không ghi lại mật khẩu hoặc token trong biên bản.

## Đối chiếu workbook 296 test case

File gốc `C:\Users\Admin\Downloads\ViGo_Test_Cases.xlsx` được giữ nguyên. Bản sao có đánh trạng thái nằm ở `ViGo_Test_Cases_Results_2026-12-12.xlsx` trong thư mục gốc backend.

Trạng thái sau đợt chạy đầu:

- Pass: 22
- Fail: 0
- Blocked: 13
- Not Run: 261

`Blocked` gồm các case cần đăng nhập bằng Member/Viewer nhưng hiện chỉ có email, chưa có mật khẩu hoặc cách lấy phiên; thêm case PNG cần chốt yêu cầu theo cột xác nhận trong workbook. `Not Run` không có nghĩa là lỗi: các case đó chưa được thực thi. Chưa phát hiện case nào thất bại trong đợt chạy này.

Các request của đợt chạy xác thực/chuyến đi hiện tại được ghi không kèm bí mật trong `target/vigo-test-cases-run-2026-12-12.json`. Các kết quả đã có từ các lần kiểm tra API trước được ghi ở cột `Evidence / ghi chú` của bản Excel và trong các mục ở trên.

Hai file `target/all-tests.log` và `target/auth-api-test.log` có trong workspace mang timestamp 25/10/2026; chúng là log cũ, không được dùng làm bằng chứng cho trạng thái trong bản Excel ngày 12/12/2026.

## Chạy lại sheet AUTH chi tiết

Đã tạo bản sao `ViGo_Test_Cases_Chi_Tiet_AUTH_Results_2026-12-12.xlsx`; file nguồn trong Downloads không bị sửa. Trong sheet AUTH của bản sao:

- Pass: 21
- Fail: 0
- Blocked: 1
- Not Run: 11

Các case 016–017 được xác minh bằng unit test cô lập: token đã dùng không thể reset lần nữa; token bị sửa một ký tự bị từ chối trước khi cập nhật mật khẩu. Các test dùng mock, không gửi email, không dùng MongoDB thật và không đổi mật khẩu tài khoản thật. Case 015 (token hết hạn) cũng được test theo cách này.

Đã gọi API thật thêm cho refresh/rotation, logout lặp, JWT giả/sai định dạng và chuỗi email bất thường; kết quả không kèm bí mật nằm trong `target/auth-extra-cases-2026-12-12.json`. Case 014 vẫn Blocked ở cấp toàn luồng: unit test xác nhận không gửi thư cho địa chỉ chưa tồn tại, nhưng chưa so sánh phản hồi HTTP của email tồn tại và không tồn tại trong môi trường mail kiểm thử.

## Những phần chưa được kiểm chứng

- Chưa đăng nhập bằng tài khoản Member và Viewer: chưa có thông tin xác thực/cách đăng nhập cho hai tài khoản đó.
- Chưa kiểm tra đầy đủ tạo và bỏ phiếu, phiếu trùng, các thao tác chạy đồng thời hoặc xung đột version.
- SSE mới được kiểm tra handshake; chưa kiểm tra event sau mutation, snapshot, reconnect hay nhiều client.
- Không có hai địa điểm đã định vị trong cùng ngày của dữ liệu đang dùng, nên Goong Directions chưa được gọi qua luồng itinerary.
- Chưa kiểm tra UI bằng Playwright/Selenium hoặc bằng tay trên trình duyệt.
- Các thao tác ghi nâng cao của finance, admin template CRUD, upload với Member/Viewer và nhiều luồng WBS khác chưa được kiểm thử.

## Cách tự chạy lại

Từ thư mục backend:

```powershell
mvn test
```

Từ thư mục frontend `D:\TLCN\vigo-frontend\vigo-frontend`:

```powershell
npm test
npm run build
npm run lint
```

Kết quả API thủ công ở trên là các quan sát trong phiên chạy, không phải log HTTP thô được lưu thành file. Báo cáo này ghi rõ những request và kết quả đã quan sát để có thể đối chiếu; các thao tác yêu cầu đăng nhập cần server chạy và tài khoản test còn hợp lệ.
