package com.vigo_be.modules.interaction.model;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "comments")
public class Comment {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId itemId;
    private ObjectId memberId;
    // Bản ghi cũ không có version cần được kiểm tra/migration trước khi sửa.
    private Long version;
    private String content;
    private Instant createdAt;
    private Instant updatedAt;
}
