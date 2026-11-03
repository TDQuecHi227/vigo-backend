package com.vigo_be.modules.trip.dto.request;

import java.time.Instant;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.model.embedded.TripInvitation.TripInvitationType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateTripInvitationRequest {

    @NotNull(message = "Invitation type is required")
    private TripInvitationType type;

    @Email(message = "Email is invalid")
    @Size(max = 320, message = "Email is too long")
    private String email;

    @NotNull(message = "Role is required")
    private TripRole role = TripRole.MEMBER;

    @Future(message = "Expiration must be in the future")
    private Instant expiresAt;

    public void setEmail(String email) {
        this.email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @JsonIgnore
    @AssertTrue(message = "Role must be MEMBER or VIEWER")
    public boolean isAllowedRole() {
        return role == null || role == TripRole.MEMBER || role == TripRole.VIEWER;
    }

    @JsonIgnore
    @AssertTrue(message = "EMAIL requires an email; LINK must not contain an email")
    public boolean isEmailConsistentWithType() {
        if (type == null) {
            return true;
        }

        if (type == TripInvitationType.EMAIL) {
            return email != null && !email.isBlank();
        }

        return email == null;
    }
}