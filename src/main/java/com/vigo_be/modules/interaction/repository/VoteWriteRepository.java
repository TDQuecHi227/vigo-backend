package com.vigo_be.modules.interaction.repository;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class VoteWriteRepository {

    private final MongoTemplate mongo;

    public Vote addOption(Vote vote, long expectedVersion, VoteOption option, Instant now) {
        Criteria criteria = writableVote(vote, expectedVersion, now)
                .and("options.placeId").ne(option.getPlaceId());
        Update update = changedAt(now).push("options", option);
        return modify(criteria, update);
    }

    public Vote replaceBallots(Vote vote, long expectedVersion, List<VoteBallot> ballots, Instant now) {
        // Danh sách đã được service thay phiếu của chính actor. CAS version ngăn ghi đè phiếu mới của người khác.
        return modify(writableVote(vote, expectedVersion, now), changedAt(now).set("ballots", ballots));
    }

    public Vote updateDeadline(Vote vote, long expectedVersion, Instant newDeadline, Instant now) {
        return modify(writableVote(vote, expectedVersion, now), changedAt(now).set("expiresAt", newDeadline));
    }

    private Criteria writableVote(Vote vote, long expectedVersion, Instant now) {
        return Criteria.where("_id").is(vote.getId())
                .and("tripId").is(vote.getTripId())
                .and("itemId").is(vote.getItemId())
                .and("version").is(expectedVersion)
                .and("status").is(Vote.VoteStatus.OPEN)
                .and("resolutionState").is(Vote.ResolutionState.PENDING)
                .and("expiresAt").gt(now);
    }

    private Update changedAt(Instant now) {
        return new Update().set("updatedAt", now).inc("version", 1L);
    }

    private Vote modify(Criteria criteria, Update update) {
        return mongo.findAndModify(Query.query(criteria), update,
                FindAndModifyOptions.options().returnNew(true), Vote.class);
    }
}
