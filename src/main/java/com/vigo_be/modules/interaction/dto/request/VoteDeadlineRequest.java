package com.vigo_be.modules.interaction.dto.request;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Dùng cho sửa deadline và reopen. Service kiểm tra quyền/trạng thái tương ứng.
@Getter
@Setter
@NoArgsConstructor
public class VoteDeadlineRequest {

    @NotNull(message = "expectedVersion là bắt buộc")
    @Positive(message = "expectedVersion phải từ 1 trở lên")
    private Long expectedVersion;

    @NotNull(message = "expiresAt là bắt buộc")
    private Instant expiresAt;
}
