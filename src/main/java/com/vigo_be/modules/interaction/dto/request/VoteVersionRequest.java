package com.vigo_be.modules.interaction.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Dùng cho close/cancel có cùng body, không tạo hai DTO giống hệt nhau.
@Getter
@Setter
@NoArgsConstructor
public class VoteVersionRequest {

    @NotNull(message = "expectedVersion là bắt buộc")
    @Positive(message = "expectedVersion phải từ 1 trở lên")
    private Long expectedVersion;
}
