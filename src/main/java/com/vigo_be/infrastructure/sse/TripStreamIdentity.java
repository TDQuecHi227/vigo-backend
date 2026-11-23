package com.vigo_be.infrastructure.sse;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.bson.types.ObjectId;

@Getter
@AllArgsConstructor
public class TripStreamIdentity {

    private final ObjectId userId;
    private final String sessionId;
    private final ObjectId membershipId;
}
