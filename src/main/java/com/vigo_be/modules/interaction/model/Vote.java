package com.vigo_be.modules.interaction.model;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "votes")
public class Vote {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId itemId;
    private VoteStatus status;
    private Instant expiresAt;
    private Instant createdAt;
    private List<VoteOption> options;
    private List<VoteBallot> ballots;

    public enum VoteStatus {
        OPEN,
        CLOSED
    }
}
