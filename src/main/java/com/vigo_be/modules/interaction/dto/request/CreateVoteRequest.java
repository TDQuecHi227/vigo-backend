package com.vigo_be.modules.interaction.dto.request;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateVoteRequest {

    @NotEmpty(message = "Phải chọn ít nhất một địa điểm")
    private List<@NotNull @Pattern(regexp = "[a-fA-F0-9]{24}") String> placeIds;

    @NotNull(message = "expiresAt là bắt buộc")
    private Instant expiresAt;

    @NotNull(message = "expectedItemVersion là bắt buộc")
    @Positive(message = "expectedItemVersion phải từ 1 trở lên")
    private Long expectedItemVersion;

    @Positive(message = "runoffDurationSeconds phải là số giây nguyên dương")
    private Long runoffDurationSeconds;
}
