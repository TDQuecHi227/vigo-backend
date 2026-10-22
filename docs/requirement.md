# ViGo — Yêu cầu dự án

> Cập nhật: 22/10/2026. Mã dự án: POSE431479. Tổng hợp yêu cầu để tra cứu; chưa phải đặc tả API hoặc xác nhận tính năng đã triển khai.

## 1. Nguồn và thứ tự ưu tiên

- **Nguồn chính:** `C:/Users/Admin/Downloads/project_charter_and_statement_of_work.md`, phiên bản 2.1, hiệu lực 25/08/2026.
- **Nguồn đối chiếu:** `E:/TLCN/Class Diagram.drawio.png` và `E:/TLCN/DataBase Diagram.drawio.png`.
- **Đã được người dùng xác nhận:** ưu tiên SOW v2.1; giới hạn là **15 người/chuyến đi**, có lịch trình mẫu và album ảnh. Hai sơ đồ cần cập nhật theo SOW.
- Thông tin chưa rõ được giữ ở mục 8; hỏi người dùng trước khi quyết định. Các quy trình trong nguồn là nội dung dự án, không tự cho phép agent lập kế hoạch hay triển khai.
- Kiến trúc và mô hình dữ liệu tra [architecture.md](architecture.md). Khi làm việc sau này, chỉ đọc mục và phần nguồn liên quan.

## 2. Mục tiêu và người dùng

ViGo — Nền Tảng Du Lịch Cộng Tác Mở tập trung việc tham khảo lịch trình, lập kế hoạch nhóm, lựa chọn địa điểm, quản lý chi phí và chia sẻ ảnh trên một nền tảng. Mục tiêu là giảm dữ liệu phân tán, cập nhật thiếu nhất quán và đối soát thủ công.

| Phạm vi vai trò | Vai trò được mô tả |
| --- | --- |
| Hệ thống | `ADMIN`, `USER` |
| Trong chuyến đi | `ORGANIZER`, `MEMBER`, `VIEWER` |

Chuyến đi mặc định **riêng tư**. Tên “Cộng Tác Mở” không xác lập quyền truy cập công khai. Ma trận quyền thao tác chi tiết chưa được cung cấp.

## 3. Yêu cầu chức năng

Các mã dưới đây chỉ dùng để tham chiếu yêu cầu, không phải danh sách task.

| Mã | Nhóm | Yêu cầu |
| --- | --- | --- |
| FR-01 | Tài khoản | Đăng ký, đăng nhập, quản lý hồ sơ, khôi phục mật khẩu, kiểm soát trạng thái tài khoản; xác thực JWT và refresh token |
| FR-02 | Chuyến đi/thành viên | Tạo, sửa, quản lý chuyến đi; mời bằng email hoặc link; quản lý thành viên và vai trò; tối đa 15 người tính cả Organizer |
| FR-03 | Lịch trình cộng tác | Tổ chức lịch theo ngày; thêm, sửa, xóa, sắp xếp hoạt động; đồng bộ thay đổi không cần tải lại trang, kiểm soát xung đột đồng thời |
| FR-04 | Lịch trình mẫu | Admin quản lý và xuất bản mẫu; người dùng tìm, lọc, xem theo điểm đến, thời lượng, ngân sách và tạo chuyến đi độc lập từ mẫu |
| FR-05 | Địa điểm | Tìm địa điểm ăn uống theo tên, loại hình, vị trí; gợi ý theo khoảng cách, giờ hoạt động, đánh giá và ngân sách; dùng quy tắc/trọng số |
| FR-06 | Bản đồ | Hiển thị địa điểm, trực quan lịch trình và tuyến đường di chuyển tham khảo |
| FR-07 | Bình chọn | Bình chọn địa điểm theo hoạt động; kéo địa điểm vào hoạt động để tạo phiên hoặc bổ sung lựa chọn chưa có |
| FR-08 | Chi phí | Ghi khoản chi, người trả và người tham gia; chia đều hoặc tỷ lệ tùy chỉnh; tính công nợ và đề xuất giảm số giao dịch thanh toán |
| FR-09 | Đối soát | Ghi thanh toán ngoài hệ thống; bên nhận xác nhận để cập nhật công nợ; ngăn xác nhận lặp |
| FR-10 | Tương tác/thông báo | Bình luận theo hoạt động và thông báo các thay đổi quan trọng của chuyến đi |
| FR-11 | Album ảnh | Upload, liệt kê, xem và tải ảnh theo chuyến đi/hoạt động; kiểm soát quyền thành viên; không bắt buộc upload đúng thời gian hoạt động |
| FR-12 | Quản trị/audit | Quản lý tài khoản, theo dõi hoạt động, tiếp nhận/xử lý báo cáo cơ bản; ghi người thao tác, thời điểm, hành động và đối tượng tác động |

Nguồn: SOW §2.1.1, §3.1.2, §3.2 và §5.1.

## 4. Quy tắc nghiệp vụ

| Mã | Ràng buộc |
| --- | --- |
| BR-01 | Tối đa 15 thành viên/chuyến đi, tính cả Organizer; phải bảo vệ giới hạn khi nhiều người tham gia đồng thời |
| BR-02 | Mỗi hoạt động tối đa một phiên bình chọn mở; mỗi thành viên chỉ có một phiếu có hiệu lực |
| BR-03 | Khi kéo địa điểm vào hoạt động: tạo phiên nếu chưa có phiên mở; nếu có thì bổ sung địa điểm chưa tồn tại |
| BR-04 | Tiền VND lưu số nguyên; tổng tiền phân bổ bằng khoản chi; tổng số dư ròng của các thành viên bằng 0 |
| BR-05 | Tách khoản chi khỏi đối soát; tính số dư động. Thanh toán ngoài hệ thống chỉ được tính vào công nợ khi bên nhận xác nhận; chống xác nhận trùng |
| BR-06 | Chuyến đi từ mẫu có định danh mới, dữ liệu độc lập; chỉnh sửa chuyến đi không thay đổi mẫu gốc |
| BR-07 | Ảnh liên kết đúng chuyến đi và hoạt động; tệp lưu riêng, metadata trong MongoDB; chặn truy cập trái phép kể cả qua URL trực tiếp |
| BR-08 | Chỉ phát sự kiện SSE sau khi lưu dữ liệu thành công; khi kết nối lại phải tải trạng thái hiện tại |

Nguồn: SOW §3.1.2–3.1.3, §3.2.6, §5.1.2–5.1.3 và §5.1.9–5.1.10.

## 5. Yêu cầu phi chức năng và bảo mật

| Nhóm | Yêu cầu |
| --- | --- |
| Giao diện | Web responsive trên desktop/mobile, ưu tiên tiếng Việt; cộng tác cần Internet |
| Đồng bộ | Chỉ tiêu tham chiếu: ít nhất 95% sự kiện cập nhật tới client trong vòng 2 giây |
| Phản hồi API | Ít nhất 95% request nghiệp vụ phản hồi trong 3 giây, không tính độ trễ bên thứ ba |
| Toàn vẹn | Sai số tài chính bằng 0; không sinh dữ liệu trùng do thao tác đồng thời; kiểm tra tham chiếu và dữ liệu đầu vào |
| Truy cập | Backend kiểm tra xác thực, RBAC và quyền sở hữu tài nguyên cho API/SSE; quyền ảnh theo chuyến đi |
| Thông tin xác thực | Hash mật khẩu bằng Argon2id hoặc bcrypt; access token ngắn hạn; refresh token được hash, luân chuyển và thu hồi; không log mật khẩu/token |
| Chống lạm dụng | Rate limit đăng nhập/đặt lại mật khẩu; validate đầu vào để phòng injection, XSS, CSRF; kiểm tra MIME thực và dung lượng ảnh |
| Giao tiếp | HTTPS/TLS, CORS chặt; bảo vệ URL ảnh hoặc ký tạm thời; secrets qua biến môi trường |
| Audit | Ghi tạo/xóa chuyến đi, đổi vai trò, sửa chi phí, xác nhận đối soát, xuất bản mẫu, upload/xóa ảnh; chống can thiệp log trái phép |
| Vận hành | SSE tự reconnect, giải phóng kết nối ngắt; log/giám sát lỗi; sao lưu MongoDB và Object Storage, kiểm tra khả năng phục hồi nhất quán |
| Tích hợp | Kiểm soát quota/ngân sách, bảo vệ API key và tuân thủ điều khoản Google Maps |

Nguồn: SOW §3 và §5.1. Các ngưỡng tải, dung lượng ảnh, thời hạn token và chính sách phục hồi cụ thể chưa được chốt.

## 6. Phạm vi bổ trợ và ngoài phạm vi

**Trong phạm vi bổ trợ:** thiết lập môi trường phát triển/kiểm thử/vận hành; triển khai Frontend/Backend/DB và dịch vụ tích hợp; chuẩn bị dữ liệu khởi tạo, kiểm thử và mẫu lịch trình; import, chuẩn hóa, export khi được phép; kiểm soát dữ liệu trùng/tham chiếu; tài liệu yêu cầu, thiết kế, API, kiểm thử, sử dụng và vận hành. Không yêu cầu di trú từ hệ thống du lịch đang hoạt động.

**Ngoài phạm vi:**

- Đặt phòng, vé, tour, bàn hoặc thực hiện chuyển tiền/cổng thanh toán.
- Ứng dụng Android/iOS native, chỉnh sửa offline rồi đồng bộ, đa ngôn ngữ toàn diện.
- AI/ML chuyên sâu, AI tự sinh lịch trình, nhận diện ảnh/video; album giới hạn thao tác cơ bản.
- Hạ tầng phân tán quy mô doanh nghiệp, sàn thương mại hoặc nghiệp vụ bán tour.

Nguồn: SOW §2, §7.2.

## 7. Nghiệm thu và ràng buộc dự án

- Đủ các phân hệ đã cam kết; phân quyền đúng; cộng tác không cần reload; mẫu sao chép độc lập; chia tiền/đối soát chính xác; ảnh liên kết và bảo vệ đúng.
- Đáp ứng các chỉ tiêu tham chiếu tại mục 5; SSE tái kết nối; vận hành Frontend trên Vercel, Backend trên Render, MongoDB Atlas và dịch vụ lưu trữ ảnh.
- Không còn lỗi Critical/High; lỗi Medium/Low được phân loại và có hướng xử lý rõ ràng.
- Bàn giao source code; Charter/SOW; SRS/PRD; thiết kế Class/DB/API/SSE/UI; tài liệu mẫu lịch trình và tích hợp ảnh; test cases, kết quả/bug reports; hướng dẫn sử dụng, triển khai/vận hành/phục hồi.
- SOW dự kiến **2 thành viên, 15 tuần**; chưa xác định ngân sách tiền cụ thể. Đây là ràng buộc nguồn, không tạo lịch hoặc task mới.
- Thay đổi phạm vi, nghiệp vụ, DB/API, tích hợp hoặc milestone cần đánh giá tác động và PM/Technical Lead thống nhất theo SOW §7.2.

Nguồn: SOW §4–7. Việc nghiệm thu thực tế chưa được thực hiện trong phạm vi viết tài liệu.

## 8. Điểm cần hỏi trước khi quyết định

- Ma trận quyền từng vai trò; chuyển Organizer, rời/xóa thành viên; hiệu lực và thu hồi lời mời.
- Luồng Google OAuth: CLASS có `LOCAL/GOOGLE` nhưng SOW chưa đặc tả chi tiết. SOW yêu cầu xác thực toàn bộ REST/SSE; cần xác định ngoại lệ cho đăng ký/đăng nhập/khôi phục mật khẩu.
- Bình chọn: hòa phiếu, hết hạn, đổi phiếu, ai đóng phiên và cách áp dụng địa điểm thắng.
- Tài chính: làm tròn/chia phần dư, sửa/xóa chi phí sau đối soát và mức tối ưu số giao dịch cần bảo đảm.
- Mẫu: ánh xạ ngày khi tạo chuyến đi, cách xử lý dữ liệu địa điểm và trọng số gợi ý.
- Ảnh: nhà cung cấp lưu trữ, MIME/dung lượng/quota, xóa/lưu giữ và thu hồi quyền; nhà cung cấp email.
- Tải đo hiệu năng, tổng user/kết nối đồng thời; thời hạn token, lịch backup, thời gian/mức mất dữ liệu chấp nhận khi phục hồi và ngân sách dịch vụ.

Các điểm khác biệt schema được lưu tại [architecture.md, mục 7](architecture.md#7-điểm-thiết-kế-chưa-chốt).
