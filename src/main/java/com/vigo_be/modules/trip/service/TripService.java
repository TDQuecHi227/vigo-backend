package com.vigo_be.modules.trip.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
import com.vigo_be.modules.trip.dto.request.UpdateTripRequest;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
import com.vigo_be.modules.trip.repository.TripRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ResponseStatusException;

@Service
@Validated
@RequiredArgsConstructor
public class TripService {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final TripMemberService tripMemberService;
    private final TripMapper tripMapper;

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripResponse createTrip(String currentUserId, @NotNull @Valid CreateTripRequest request) {
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Instant now = Instant.now();

        Trip trip = new Trip();
        trip.setId(new ObjectId());
        trip.setName(request.getName().strip());
        trip.setDestination(request.getDestination().strip());
        trip.setStartDate(request.getStartDate());
        trip.setEndDate(request.getEndDate());
        trip.setEstimatedBudget(request.getEstimatedBudget());
        trip.setInvitations(new ArrayList<>());
        trip.setItineraryDays(new ArrayList<>());
        trip.setUpdatedAt(now);
        Trip savedTrip = tripRepository.save(trip);

        TripMember organizer = new TripMember();
        organizer.setTripId(savedTrip.getId());
        organizer.setUserId(userId);
        organizer.setRole(TripRole.ORGANIZER);
        organizer.setJoinedAt(now);
        tripMemberRepository.save(organizer);

        return tripMapper.toResponse(savedTrip, true);
    }

    public Page<TripResponse> getTrips(String currentUserId, @NotNull Pageable pageable) {
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Map<ObjectId, TripMember> memberships = tripMemberRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(TripMember::getTripId, Function.identity(), (first, second) -> first));
        if (memberships.isEmpty()) {
            return Page.empty(pageable);
        }
        return tripRepository.findByIdIn(memberships.keySet(), pageable)
                .map(trip -> tripMapper.toResponse(trip,
                        memberships.get(trip.getId()).getRole() == TripRole.ORGANIZER));
    }

    public TripResponse getTripById(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Trip trip = findTrip(id);
        TripMember membership = tripMemberService.requireMember(id, userId);
        return tripMapper.toResponse(trip, membership.getRole() == TripRole.ORGANIZER);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripResponse updateTrip(String tripId, String currentUserId,
                                   @NotNull @Valid UpdateTripRequest request) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Trip trip = findTrip(id);
        tripMemberService.requireOrganizer(id, userId);

        Instant startDate = request.getStartDate() != null ? request.getStartDate() : trip.getStartDate();
        Instant endDate = request.getEndDate() != null ? request.getEndDate() : trip.getEndDate();
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "End date must be on or after start date");
        }

        if (request.getName() != null) {
            trip.setName(request.getName().strip());
        }
        if (request.getDestination() != null) {
            trip.setDestination(request.getDestination().strip());
        }
        trip.setStartDate(startDate);
        trip.setEndDate(endDate);
        if (request.getEstimatedBudget() != null) {
            trip.setEstimatedBudget(request.getEstimatedBudget());
        }
        trip.setUpdatedAt(Instant.now());
        return tripMapper.toResponse(tripRepository.save(trip), true);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void deleteTrip(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Trip trip = findTrip(id);
        tripMemberService.requireOrganizer(id, userId);
        tripMemberRepository.deleteByTripId(id);
        tripRepository.delete(trip);
    }

    private Trip findTrip(ObjectId tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
