package com.vigo_be.modules.interaction.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class UpdateCommentRequest {

    @NotBlank(message = "Nội dung bình luận không được để trống")
    @Size(max = 2000, message = "Bình luận không được vượt quá 2.000 ký tự")
    private String content;

    @NotNull(message = "expectedVersion là bắt buộc")
    @Positive(message = "expectedVersion phải từ 1 trở lên")
    private Long expectedVersion;
}
