# Vigo — Mục tiêu sản phẩm đã xác nhận

> Ngày xác nhận: 23/10/2026. Nguồn: cuộc phỏng vấn trực tiếp với người dùng bằng skill `interview-me`; người dùng đã xác nhận bản tóm tắt mục tiêu và yêu cầu lưu tài liệu này.
> Tài liệu ghi nhận ý định sản phẩm, chưa phải đặc tả kỹ thuật hoặc xác nhận các chức năng đã được triển khai.

## 1. Vấn đề cần giải quyết

Khi chuẩn bị chuyến đi, các thành viên trong nhóm phối hợp rời rạc và phải sử dụng nhiều ứng dụng để lên ý tưởng, đề xuất địa điểm và thống nhất kế hoạch.

Vigo cung cấp một website để mọi người cùng đóng góp địa điểm, bình chọn và hình thành lịch trình chung. Sau khi đi, thành viên có thể chia sẻ ảnh để những người có nhu cầu tải về.

## 2. Người dùng và bối cảnh

- Phục vụ người đi du lịch một mình hoặc cùng nhóm bạn, tối đa 15 người trong một chuyến đi, tính cả người tổ chức.
- Trước mắt phục vụ đồ án tiểu luận chuyên ngành, đồng thời hướng tới có một số người dùng thật.
- Có thể phát triển tiếp thành đồ án tốt nghiệp.
- Tại thời điểm phỏng vấn, còn khoảng 8–9 tuần đến hạn nộp tiểu luận; chưa chốt ngày nộp cụ thể.

## 3. Phạm vi và luồng chính

### Tham gia chuyến đi

- Người tổ chức mời thành viên bằng link hoặc email.
- Người được mời phải đăng nhập tài khoản Vigo trước khi tham gia.

### Tạo lịch trình và hoạt động

- Lịch trình được tổ chức theo từng ngày.
- Chỉ người tổ chức được tạo hoạt động và đặt khung giờ.
- Mỗi hoạt động có giờ bắt đầu, giờ kết thúc và địa điểm sau khi được chốt. Ví dụ: ngày 1, ăn sáng từ 07:00 đến 08:00 tại quán A.

### Tìm địa điểm và bình chọn

1. Tại phần lên lịch, người dùng nhập địa điểm vào ô tìm kiếm để nhận các địa điểm gợi ý.
2. Người dùng kéo thả địa điểm từ kết quả tìm kiếm vào vùng bình chọn để tạo cuộc bình chọn hoặc thêm lựa chọn vào cuộc bình chọn hiện có.
3. Mỗi cuộc bình chọn dành cho một hoạt động cụ thể.
4. Các thành viên có ý kiến đều có thể đề xuất địa điểm; mọi thành viên có thể bình chọn cho nhiều địa điểm mình thấy phù hợp trong cùng một cuộc bình chọn.
5. Người tổ chức quyết định thời điểm đóng cuộc bình chọn và chốt lịch trình.
6. Địa điểm có số phiếu cao nhất được chọn cho hoạt động.
7. Nếu nhiều địa điểm cùng có số phiếu cao nhất, mở vòng bình chọn mới chỉ gồm các địa điểm đồng hạng đó.

### Chia sẻ ảnh

- Thành viên upload ảnh đã chụp theo ngày trong chuyến đi.
- Các thành viên khác có thể xem và download ảnh có nhu cầu lưu về.

## 4. Tiêu chí thành công ở mức mục tiêu

- Hoàn thành phiên bản dùng được trong thời gian còn lại đến hạn nộp tiểu luận.
- Một nhóm có thể tham gia, đóng góp địa điểm, bình chọn và hoàn thiện lịch trình trên cùng một website.
- Thành viên có thể chia sẻ và tải ảnh chuyến đi.
- Ngoài đáp ứng đồ án, có một số người dùng thật sử dụng sản phẩm. Chưa đặt chỉ tiêu số lượng cụ thể.

## 5. Ngoài phạm vi đã xác nhận

- Phiên bản đầu không có chat nhóm.
- Cuộc phỏng vấn này chưa chốt thiết kế kỹ thuật, API, mô hình dữ liệu, nhà cung cấp dịch vụ hoặc kế hoạch triển khai.

## 6. Liên hệ với tài liệu hiện có

- Tham khảo [yêu cầu dự án](../requirement.md) và [kiến trúc hệ thống](../architecture.md) để biết bối cảnh đã ghi nhận trước cuộc phỏng vấn.
- Quyết định mới về bình chọn là **mỗi thành viên được chọn nhiều địa điểm trong một cuộc bình chọn**. Điều này khác với BR-02 trong `requirement.md`, hiện ghi mỗi thành viên chỉ có một phiếu có hiệu lực; cần đối chiếu khi cập nhật đặc tả.
- Album ảnh được xác nhận theo ngày trong cuộc phỏng vấn này; tài liệu trước mô tả liên kết ảnh với chuyến đi/hoạt động. Cách tổ chức chi tiết cần được làm rõ khi đặc tả.
- Các nội dung như lịch trình mẫu, chi phí, đối soát, bản đồ, bình luận, thông báo và quản trị có trong tài liệu trước nhưng chưa được xác nhận lại về phạm vi phiên bản đầu trong cuộc phỏng vấn này. Không tự suy ra rằng chúng đã bị loại bỏ.

Các chi tiết chưa chốt, chẳng hạn thay đổi phiếu, xử lý vòng bình chọn lại tiếp tục hòa, quy trình cho chuyến đi cá nhân và giới hạn upload ảnh, sẽ được làm rõ khi viết đặc tả. Không coi các chi tiết này là quyết định đã được người dùng xác nhận.
