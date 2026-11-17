package com.vigo_be.modules.interaction.repository;

import java.time.Instant;

import com.vigo_be.modules.interaction.model.Comment;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CommentWriteRepository {

    private final MongoTemplate mongo;

    public Comment updateContent(Comment currentComment, long expectedVersion, String content, Instant now) {
        Query query = matchingVersion(currentComment, expectedVersion);
        Update update = new Update()
                .set("content", content)
                .set("updatedAt", now)
                .inc("version", 1L);

        // Kiểm tra version và ghi phải cùng một thao tác DB.
        // Nếu chỉ đọc version trong Java rồi save, request khác có thể ghi chen vào.
        return mongo.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true), Comment.class);
    }

    public boolean delete(Comment currentComment, long expectedVersion) {
        Query query = matchingVersion(currentComment, expectedVersion);
        return mongo.remove(query, Comment.class).getDeletedCount() == 1;
    }

    private Query matchingVersion(Comment comment, long expectedVersion) {
        Criteria criteria = Criteria.where("_id").is(comment.getId())
                .and("tripId").is(comment.getTripId())
                .and("itemId").is(comment.getItemId())
                .and("memberId").is(comment.getMemberId())
                .and("version").is(expectedVersion);
        return Query.query(criteria);
    }
}
