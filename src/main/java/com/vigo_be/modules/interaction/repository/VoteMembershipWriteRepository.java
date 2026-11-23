package com.vigo_be.modules.interaction.repository;

import java.time.Instant;

import com.vigo_be.modules.interaction.model.Vote;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class VoteMembershipWriteRepository {

    private final MongoTemplate mongo;

    public Vote applyRevocation(Vote desired, long expectedVersion, Instant now) {
        Query query = Query.query(Criteria.where("_id").is(desired.getId())
                .and("tripId").is(desired.getTripId()).and("itemId").is(desired.getItemId())
                .and("version").is(expectedVersion));
        Update update = new Update().set("ballots", desired.getBallots())
                .set("status", desired.getStatus()).set("resolutionState", desired.getResolutionState())
                .set("closeReason", desired.getCloseReason())
                .set("closedWithoutBallots", desired.getClosedWithoutBallots())
                .set("selectedOptionId", desired.getSelectedOptionId())
                .set("reconfirmationRequired", desired.getReconfirmationRequired())
                .set("updatedAt", now).inc("version", 1L);
        // Không dùng điều kiện OPEN: thu hồi phiếu áp dụng cả Vote đã đóng và lịch sử.
        // Không đổi deadline, option, địa điểm item hoặc reset lượt đã dùng ở root.
        return mongo.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true), Vote.class);
    }
}
