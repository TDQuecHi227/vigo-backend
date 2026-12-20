package com.vigo_be.modules.trip.service;

import com.vigo_be.modules.finance.model.FinanceMoney;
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
import com.vigo_be.modules.itinerary.service.ItineraryPreviewTokenService;
import com.vigo_be.modules.trip.dto.request.TripDateRangePreviewRequest;
import com.vigo_be.modules.trip.dto.response.TripDateRangePreviewResponse;
import com.vigo_be.modules.trip.dto.request.ApplyTripDateRangeRequest;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
@Service
@Validated
@RequiredArgsConstructor
public class TripService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final TripMemberService tripMemberService;
    private final TripMapper tripMapper;
    private final ItinerarySchedule itinerarySchedule;
    private final TripItineraryWriteRepository itineraryWriteRepository;
    private final TripCollaborationGuard collaborationGuard;
    private final InteractionCleanup interactionCleanup;
    private final TripDataCleanup tripDataCleanup;
    private final TripEventPublisher events;
    private final ItineraryPreviewTokenService previewTokenService;

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripResponse createTrip(String currentUserId, @NotNull @Valid CreateTripRequest request) {
        ObjectId userId = TripIds.parse(currentUserId, "User ID");
        FinanceMoney.requireValidBudget(request.getEstimatedBudget());
        Instant now = Instant.now();

        Trip trip = new Trip();
        trip.setId(new ObjectId());
        trip.setName(request.getName().strip());
        trip.setDestination(request.getDestination().strip());
        trip.setLatitude(request.getLatitude());
        trip.setLongitude(request.getLongitude());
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

        String name = request.getName() == null ? trip.getName() : request.getName().strip();
        String destination = request.getDestination() == null ? trip.getDestination() : request.getDestination().strip();
        Double latitude = request.getLatitude() == null ? trip.getLatitude() : request.getLatitude();
        Double longitude = request.getLongitude() == null ? trip.getLongitude() : request.getLongitude();
        FinanceMoney.requireValidBudget(request.getEstimatedBudget());
        var estimatedBudget = request.getEstimatedBudget() == null ? trip.getEstimatedBudget() : request.getEstimatedBudget();

        List<String> changedFields = new ArrayList<>();
        addChangedField(changedFields, "name", trip.getName(), name);
        addChangedField(changedFields, "destination", trip.getDestination(), destination);
        addChangedField(changedFields, "latitude", trip.getLatitude(), latitude);
        addChangedField(changedFields, "longitude", trip.getLongitude(), longitude);
        addChangedField(changedFields, "startDate", trip.getStartDate(), startDate);
        addChangedField(changedFields, "endDate", trip.getEndDate(), endDate);
        addChangedField(changedFields, "estimatedBudget", trip.getEstimatedBudget(), estimatedBudget);
        if (changedFields.isEmpty()) {
            return tripMapper.toResponse(trip, true);
        }

        // Giữ nguyên kiểm soát ghi theo phiên bản cho lần cập nhật có thay đổi.
        collaborationGuard.acquire(id);
        tripMemberService.requireOrganizer(id, userId);
        trip = findTrip(id);
        expectedVersion = trip.getCollaborationVersion();

        if (datesChanged) {
            trip.setItineraryDays(
                    itinerarySchedule.rebaseDays(
                            trip.getItineraryDays(),
                            startDate,
                            endDate
                    )
            );
        }

        trip.setName(name);
        trip.setDestination(destination);
        trip.setLatitude(latitude);
        trip.setLongitude(longitude);
        trip.setEstimatedBudget(estimatedBudget);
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

        List<String> affectedDayIds = datesChanged
                ? trip.getItineraryDays().stream().map(day -> day.getId().toHexString()).toList()
                : List.of();
        events.publishAfterCommit(new TripEvent(
                UUID.randomUUID().toString(),
                datesChanged ? TripEvent.EventType.ITINERARY_UPDATED : TripEvent.EventType.TRIP_UPDATED,
                id.toHexString(), id.toHexString(), null,
                datesChanged ? TripEvent.Action.DATES_CHANGED : TripEvent.Action.UPDATED,
                trip.getCollaborationVersion(), now,
                affectedDayIds, List.of(), List.of(), null, userId.toHexString(), changedFields));

        return tripMapper.toResponse(trip, true);
    }

    private static void addChangedField(List<String> changedFields, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changedFields.add(field);
        }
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
        tripDataCleanup.deleteForTrip(id);
        tripMemberRepository.deleteByTripId(id);
        tripRepository.delete(trip);
    }

    public TripDateRangePreviewResponse previewDateRange(
            String tripId,
            String currentUserId,
            @NotNull @Valid TripDateRangePreviewRequest request
    ) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");

        tripMemberService.requireOrganizer(id, userId);

        Instant newStartDate = request.getStartDate();
        Instant newEndDate = request.getEndDate();

        if (newStartDate == null || newEndDate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày bắt đầu và ngày kết thúc là bắt buộc");
        }
        if (newEndDate.isBefore(newStartDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày kết thúc phải bằng hoặc sau ngày bắt đầu");
        }

        Trip trip = findTrip(id);
        List<ItineraryDay> existingDays = trip.getItineraryDays() == null ? List.of() : trip.getItineraryDays();
        List<ItineraryDay> newDays = itinerarySchedule.createDays(newStartDate, newEndDate);

        int oldDaysCount = existingDays.size();
        int newDaysCount = newDays.size();
        int minDays = Math.min(oldDaysCount, newDaysCount);

        List<TripDateRangePreviewResponse.DayMapping> mappings = new ArrayList<>();
        List<String> removedDayIds = new ArrayList<>();
        List<String> removedItemIds = new ArrayList<>();
        List<ObjectId> removedItemObjectIds = new ArrayList<>();

        for (int i = 0; i < minDays; i++) {
            ItineraryDay oldDay = existingDays.get(i);
            ItineraryDay newDay = newDays.get(i);
            LocalDate oldDate = oldDay.getDate().atZone(ZONE).toLocalDate();
            LocalDate newDate = newDay.getDate().atZone(ZONE).toLocalDate();
            mappings.add(new TripDateRangePreviewResponse.DayMapping(
                    oldDay.getId() == null ? null : oldDay.getId().toHexString(),
                    i + 1,
                    oldDate,
                    i + 1,
                    newDate
            ));
        }

        if (newDaysCount < oldDaysCount) {
            for (int i = newDaysCount; i < oldDaysCount; i++) {
                ItineraryDay removedDay = existingDays.get(i);
                if (removedDay.getId() != null) {
                    removedDayIds.add(removedDay.getId().toHexString());
                }
                if (removedDay.getItems() != null) {
                    for (ItineraryItem item : removedDay.getItems()) {
                        if (item.getId() != null) {
                            removedItemIds.add(item.getId().toHexString());
                            removedItemObjectIds.add(item.getId());
                        }
                    }
                }
            }
        }

        InteractionCleanupPreview cleanupPreview =
                interactionCleanup.previewForItems(id, removedItemObjectIds);
        long voteCount = cleanupPreview.getVoteCount();
        long commentCount = cleanupPreview.getCommentCount();
        boolean requiresDeletionConfirmation = !removedItemIds.isEmpty() || !removedDayIds.isEmpty();

        List<ItineraryDay> tempRetainedDays = new ArrayList<>();
        for (int i = 0; i < minDays; i++) {
            ItineraryDay oldDay = existingDays.get(i);
            ItineraryDay tempDay = new ItineraryDay();
            tempDay.setId(oldDay.getId());
            tempDay.setDate(newDays.get(i).getDate());
            tempDay.setItems(oldDay.getItems() == null ? List.of() : oldDay.getItems());
            tempRetainedDays.add(tempDay);
        }

        for (ItineraryDay day : tempRetainedDays) {
            if (day.getItems() == null) continue;
            for (ItineraryItem item : day.getItems()) {
                ItinerarySchedule.TimeRange range = itinerarySchedule.resolveTimeRange(
                        day.getDate(),
                        newEndDate,
                        item.getStartTime(),
                        item.getEndTime()
                );
                itinerarySchedule.validateNoOverlap(
                        tempRetainedDays,
                        newEndDate,
                        range,
                        item.getId(),
                        Boolean.TRUE.equals(item.getFlexible())
                );
            }
        }

        long collaborationVersion = trip.getCollaborationVersion() == null ? 0L : trip.getCollaborationVersion();
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));

        String previewToken = previewTokenService.generateDateRangeToken(
                userId.toHexString(),
                id.toHexString(),
                newStartDate,
                newEndDate,
                collaborationVersion,
                removedDayIds,
                removedItemIds,
                voteCount,
                commentCount,
                expiresAt
        );

        return new TripDateRangePreviewResponse(
                trip.getStartDate(),
                trip.getEndDate(),
                newStartDate,
                newEndDate,
                mappings,
                removedDayIds,
                removedItemIds,
                voteCount,
                commentCount,
                requiresDeletionConfirmation,
                collaborationVersion,
                previewToken,
                expiresAt
        );
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripResponse applyDateRange(
            String tripId,
            String currentUserId,
            @NotNull @Valid ApplyTripDateRangeRequest request
    ) {
        ObjectId id = TripIds.parse(tripId, "Trip ID");
        ObjectId userId = TripIds.parse(currentUserId, "User ID");

        tripMemberService.requireOrganizer(id, userId);

        ItineraryPreviewTokenService.DateRangeClaims claims =
                previewTokenService.parseAndVerifyDateRangeToken(request.getPreviewToken());

        if (!claims.actorId().equals(userId.toHexString())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Token xác nhận không thuộc về người dùng hiện tại"
            );
        }

        if (!claims.tripId().equals(id.toHexString())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Token xác nhận không khớp với chuyến đi"
            );
        }

        collaborationGuard.acquire(id);
        tripMemberService.requireOrganizer(id, userId);

        Trip trip = findTrip(id);

        long expectedCollaborationVersion = claims.collaborationVersion() + 1;
        if (trip.getCollaborationVersion() == null
                || trip.getCollaborationVersion() != expectedCollaborationVersion) {
            throw new ItineraryConflictException(
                    "PREVIEW_STALE",
                    "Chuyến đi đã thay đổi sau khi preview. Vui lòng tải lại preview mới."
            );
        }

        List<ObjectId> removedItemObjectIds = claims.removedItemIds() == null
                ? List.of()
                : claims.removedItemIds().stream().map(ObjectId::new).toList();

        InteractionCleanupPreview currentPreview =
                interactionCleanup.previewForItems(id, removedItemObjectIds);
        if (currentPreview.getVoteCount() != claims.voteCount()
                || currentPreview.getCommentCount() != claims.commentCount()) {
            throw new ItineraryConflictException(
                    "PREVIEW_STALE",
                    "Số lượng tương tác đã thay đổi sau khi preview. Vui lòng tải lại preview mới."
            );
        }

        if (!removedItemObjectIds.isEmpty()) {
            interactionCleanup.deleteForItems(id, removedItemObjectIds);
            tripDataCleanup.deleteForItems(id, removedItemObjectIds);
        }

        List<ItineraryDay> oldDays = trip.getItineraryDays() == null ? List.of() : trip.getItineraryDays();
        List<ItineraryDay> newDays = itinerarySchedule.createDays(claims.newStartDate(), claims.newEndDate());
        int minDays = Math.min(oldDays.size(), newDays.size());

        for (int i = 0; i < minDays; i++) {
            ItineraryDay oldDay = oldDays.get(i);
            ItineraryDay newDay = newDays.get(i);
            newDay.setId(oldDay.getId());
            newDay.setItems(oldDay.getItems() == null ? new ArrayList<>() : new ArrayList<>(oldDay.getItems()));
        }

        for (ItineraryDay day : newDays) {
            if (day.getItems() == null) continue;
            for (ItineraryItem item : day.getItems()) {
                ItinerarySchedule.TimeRange range = itinerarySchedule.resolveTimeRange(
                        day.getDate(),
                        claims.newEndDate(),
                        item.getStartTime(),
                        item.getEndTime()
                );
                itinerarySchedule.validateNoOverlap(
                        newDays,
                        claims.newEndDate(),
                        range,
                        item.getId(),
                        Boolean.TRUE.equals(item.getFlexible())
                );
            }
        }

        List<String> changedFields = new ArrayList<>();
        addChangedField(changedFields, "startDate", trip.getStartDate(), claims.newStartDate());
        addChangedField(changedFields, "endDate", trip.getEndDate(), claims.newEndDate());
        trip.setStartDate(claims.newStartDate());
        trip.setEndDate(claims.newEndDate());
        trip.setItineraryDays(newDays);

        Instant now = Instant.now();
        boolean saved = itineraryWriteRepository.saveTripDetails(
                trip,
                trip.getCollaborationVersion(),
                now
        );

        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Chuyến đi đã thay đổi. Vui lòng tải lại."
            );
        }

        List<String> affectedDayIds = newDays.stream().map(d -> d.getId().toHexString()).toList();
        List<String> affectedItemIds = newDays.stream()
                .filter(d -> d.getItems() != null)
                .flatMap(d -> d.getItems().stream())
                .map(i -> i.getId().toHexString())
                .toList();
        List<String> removedItemIds = claims.removedItemIds() == null ? List.of() : claims.removedItemIds();

        events.publishAfterCommit(new TripEvent(
                UUID.randomUUID().toString(),
                TripEvent.EventType.ITINERARY_UPDATED,
                id.toHexString(),
                id.toHexString(),
                null,
                TripEvent.Action.DATES_CHANGED,
                trip.getCollaborationVersion(),
                now,
                affectedDayIds,
                affectedItemIds,
                removedItemIds,
                null,
                userId.toHexString(),
                changedFields
        ));

        return tripMapper.toResponse(trip, true);
    }

    private Trip findTrip(ObjectId tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
