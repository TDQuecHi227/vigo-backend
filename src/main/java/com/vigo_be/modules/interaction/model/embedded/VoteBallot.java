package com.vigo_be.modules.interaction.model.embedded;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;

@Getter
@Setter
@NoArgsConstructor
public class VoteBallot {

    private ObjectId userId;
    private ObjectId optionId;
    private Instant voteAt;
}
