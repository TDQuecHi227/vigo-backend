package com.vigo_be.modules.interaction.dto.request;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AddVoteOptionRequest {

    @NotBlank(message = "placeId là bắt buộc")
    @Pattern(regexp = "[a-fA-F0-9]{24}", message = "placeId phải là ObjectId hợp lệ")
    private String placeId;

    // Service đợt 3 yêu cầu khi tạo Vote đầu tiên, không cho sửa khi chỉ thêm option.
    private Instant expiresAt;

    @Positive(message = "runoffDurationSeconds phải là số giây nguyên dương")
    private Long runoffDurationSeconds;

    // Bắt buộc nếu thêm vào Vote đã có; để trống khi khởi tạo Vote đầu tiên.
    @Positive(message = "expectedVersion phải từ 1 trở lên")
    private Long expectedVersion;
}
