package com.vigo_be.modules.trip.model.embedded;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
@Getter
@Setter
@NoArgsConstructor
public class TripInvitation {

    @Id
    private ObjectId id;

    private TripInvitationType type;
    private String email;
    private String token;
    private TripRole role;
    private Instant expiresAt;
    private TripInvitationStatus status;
    private Instant createdAt;

    public enum TripInvitationStatus {
        ACTIVE,
        EXPIRED,
        REVOKED,
        CONSUMED
    }
    public enum TripInvitationType {
        EMAIL,
        LINK
    }
}
