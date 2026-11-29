package com.vigo_be.modules.trip.controller;

import java.util.List;

import com.vigo_be.modules.trip.dto.request.UpdateTripMemberRoleRequest;
import com.vigo_be.modules.trip.dto.response.TripMemberResponse;
import com.vigo_be.modules.trip.service.TripMemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trips/{tripId}/members")
@RequiredArgsConstructor
public class TripMemberController {

    private final TripMemberService tripMemberService;

    @GetMapping
    public List<TripMemberResponse> getTripMembers(@PathVariable String tripId, Authentication authentication) {
        return tripMemberService.getTripMembers(tripId, TripAuthentication.currentUserId(authentication));
    }

    @PatchMapping("/{memberUserId}/role")
    public TripMemberResponse updateMemberRole(@PathVariable String tripId, @PathVariable String memberUserId,
                                               Authentication authentication,
                                               @Valid @RequestBody UpdateTripMemberRoleRequest request) {
        return tripMemberService.updateMemberRole(tripId, TripAuthentication.currentUserId(authentication),
                memberUserId, request.getRole());
    }

    @DeleteMapping("/{memberUserId}")
    public ResponseEntity<String> removeMember(@PathVariable String tripId, @PathVariable String memberUserId,
                                             Authentication authentication) {
        tripMemberService.removeMember(tripId, TripAuthentication.currentUserId(authentication), memberUserId);
        return ResponseEntity.ok("Đã xóa thành viên khỏi chuyến đi");
    }

    @DeleteMapping("/me")
    public ResponseEntity<String> leaveTrip(@PathVariable String tripId, Authentication authentication) {
        tripMemberService.leaveTrip(tripId, TripAuthentication.currentUserId(authentication));
        return ResponseEntity.ok("Đã rời khỏi chuyến đi");
    }
}
