package com.vigo_be.modules.interaction.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ConfirmVoteRequest {

    @NotNull(message = "expectedVersion là bắt buộc")
    @Positive(message = "expectedVersion phải từ 1 trở lên")
    private Long expectedVersion;

    @NotNull(message = "expectedItemVersion là bắt buộc")
    @Positive(message = "expectedItemVersion phải từ 1 trở lên")
    private Long expectedItemVersion;

    @NotBlank(message = "optionId là bắt buộc")
    @Pattern(regexp = "[a-fA-F0-9]{24}", message = "optionId phải là ObjectId hợp lệ")
    private String optionId;
}
