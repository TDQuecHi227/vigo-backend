package com.vigo_be.modules.trip.service;

import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripEvent;
import java.util.UUID;
import java.util.List;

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
import com.vigo_be.modules.itinerary.service.ItinerarySchedule;
import java.util.Objects;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
@Service
@Validated
@RequiredArgsConstructor
public class TripService {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final TripMemberService tripMemberService;
    private final TripMapper tripMapper;
    private final ItinerarySchedule itinerarySchedule;
    private final TripItineraryWriteRepository itineraryWriteRepository;
    private final TripCollaborationGuard collaborationGuard;
    private final InteractionCleanup interactionCleanup;
    private final TripEventPublisher events;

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
        trip.setItineraryDays(itinerarySchedule.createDays(
                request.getStartDate(),
                request.getEndDate()));
        trip.setCollaborationVersion(0L);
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
    public TripResponse updateTrip(
            String tripId,
            String currentUserId,
            @NotNull @Valid UpdateTripRequest request
    ) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");

        tripMemberService.requireOrganizer(id, userId);

        Trip trip = findTrip(id);
        Long expectedVersion = trip.getCollaborationVersion();
        Long currentVersion = expectedVersion == null
                ? 0L
                : expectedVersion;

        if (!Objects.equals(
                request.getExpectedCollaborationVersion(),
                currentVersion
        )) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Chuyến đi đã thay đổi. Vui lòng tải lại."
            );
        }

        // Kiểm tra version client trước khi guard tăng counter; sau đó lấy lại snapshot vừa được khóa ghi.
        collaborationGuard.acquire(id);
        tripMemberService.requireOrganizer(id, userId);
        trip = findTrip(id);
        expectedVersion = trip.getCollaborationVersion();

        Instant startDate = request.getStartDate() != null
                ? request.getStartDate()
                : trip.getStartDate();

        Instant endDate = request.getEndDate() != null
                ? request.getEndDate()
                : trip.getEndDate();

        if (startDate == null || endDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày đi và ngày về là bắt buộc"
            );
        }

        if (endDate.isBefore(startDate)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày về phải bằng hoặc sau ngày đi"
            );
        }

        boolean datesChanged =
                !Objects.equals(startDate, trip.getStartDate())
                || !Objects.equals(endDate, trip.getEndDate());

        if (datesChanged) {
            trip.setItineraryDays(
                    itinerarySchedule.rebaseDays(
                            trip.getItineraryDays(),
                            startDate,
                            endDate
                    )
            );
        }

        if (request.getName() != null) {
            trip.setName(request.getName().strip());
        }

        if (request.getDestination() != null) {
            trip.setDestination(request.getDestination().strip());
        }

        if (request.getEstimatedBudget() != null) {
            trip.setEstimatedBudget(request.getEstimatedBudget());
        }

        trip.setStartDate(startDate);
        trip.setEndDate(endDate);

        Instant now = Instant.now();

        boolean saved = itineraryWriteRepository.saveTripDetails(
                trip,
                expectedVersion,
                now
        );

        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Chuyến đi đã thay đổi. Vui lòng tải lại."
            );
        }

        // Đồng bộ object trong bộ nhớ với dữ liệu vừa lưu.
        trip.setCollaborationVersion(
                expectedVersion == null ? 1L : expectedVersion + 1
        );
        trip.setUpdatedAt(now);

        if (datesChanged) {
            events.publishAfterCommit(new TripEvent(
                    UUID.randomUUID().toString(), TripEvent.EventType.ITINERARY_UPDATED,
                    id.toHexString(), id.toHexString(), null, TripEvent.Action.DATES_CHANGED,
                    trip.getCollaborationVersion(), now,
                    trip.getItineraryDays().stream().map(day -> day.getId().toHexString()).toList(),
                    List.of(), List.of()));
        }

        return tripMapper.toResponse(trip, true);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void deleteTrip(String tripId, String currentUserId) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        Trip trip = findTrip(id);
        tripMemberService.requireOrganizer(id, userId);
        collaborationGuard.acquire(id);
        tripMemberService.requireOrganizer(id, userId);
        interactionCleanup.deleteForTrip(id);
        tripMemberRepository.deleteByTripId(id);
        tripRepository.delete(trip);
    }

    private Trip findTrip(ObjectId tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
