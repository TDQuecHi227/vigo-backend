package com.vigo_be.modules.trip.model.embedded;

import java.time.Instant;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;

@Getter
@Setter
@NoArgsConstructor
public class TripInvitation {

    @Id
    private ObjectId id;

    private TripInvitationType type;
    private String email;
    private String tokenHash;
    private TripRole role;

    private ObjectId createdBy;
    private Instant createdAt;
    private Instant expiresAt;

    private TripInvitationStatus status;
    private EmailDeliveryStatus emailDeliveryStatus;
    private Instant lastSentAt;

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

    public enum EmailDeliveryStatus {
        NOT_APPLICABLE,
        PENDING,
        SENT,
        FAILED
    }
}