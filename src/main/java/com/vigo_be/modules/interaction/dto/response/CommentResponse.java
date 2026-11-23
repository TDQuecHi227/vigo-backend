package com.vigo_be.modules.interaction.dto.response;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CommentResponse {

    private String id;
    private String tripId;
    private String itemId;
    private String memberId;
    private String authorUserId;
    private String displayName;
    private String content;
    private long version;
    private Instant createdAt;
    private Instant updatedAt;
}
