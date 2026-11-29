package com.vigo_be.modules.interaction.repository;

import java.time.Instant;
import com.vigo_be.modules.interaction.exception.InteractionException;
import com.vigo_be.modules.interaction.model.Vote;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class VoteLifecycleWriteRepository {
    private final MongoTemplate mongo;

    /** Only lifecycle fields are written; the expected version protects concurrent ballots. */
    public void save(Vote vote, Instant now) {
        long expectedVersion = vote.getVersion();
        Query query = Query.query(Criteria.where("_id").is(vote.getId())
                .and("tripId").is(vote.getTripId()).and("itemId").is(vote.getItemId())
                .and("version").is(expectedVersion));
        Update update = new Update().set("status", vote.getStatus())
                .set("resolutionState", vote.getResolutionState()).set("closeReason", vote.getCloseReason())
                .set("closedWithoutBallots", vote.getClosedWithoutBallots())
                .set("expiresAt", vote.getExpiresAt()).set("selectedOptionId", vote.getSelectedOptionId())
                .set("tieBreakUsed", vote.getTieBreakUsed()).set("noBallotRetryUsed", vote.getNoBallotRetryUsed())
                .set("activeVoteId", vote.getActiveVoteId()).set("currentCycle", vote.getCurrentCycle())
                .set("reconfirmationRequired", vote.getReconfirmationRequired())
                .set("updatedAt", now).inc("version", 1L);
        if (mongo.updateFirst(query, update, Vote.class).getMatchedCount() != 1) {
            throw InteractionException.versionConflict();
        }
        vote.setVersion(expectedVersion + 1);
        vote.setUpdatedAt(now);
    }
}
