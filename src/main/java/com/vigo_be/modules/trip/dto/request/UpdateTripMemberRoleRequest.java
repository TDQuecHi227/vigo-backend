package com.vigo_be.modules.trip.dto.request;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class UpdateTripMemberRoleRequest {

    @NotNull(message = "Role is required")
    private TripRole role;
}
