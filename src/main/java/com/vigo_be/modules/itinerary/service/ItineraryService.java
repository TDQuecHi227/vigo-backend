package com.vigo_be.modules.itinerary.service;

import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripEvent;
import java.util.UUID;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.util.Comparator;
import com.vigo_be.modules.itinerary.dto.response.ItineraryResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.service.TripService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.vigo_be.modules.itinerary.dto.request.CreateItineraryItemRequest;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.trip.service.TripMapper;
import com.vigo_be.modules.trip.service.TripMemberService;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.vigo_be.modules.itinerary.dto.request.UpdateItineraryItemRequest;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;
@Service
@RequiredArgsConstructor
public class ItineraryService {

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    private final TripService tripService;
    private final TripRepository tripRepository;
    private final TripMemberService tripMemberService;
    private final TripMapper tripMapper;
    private final ItinerarySchedule itinerarySchedule;
    private final TripItineraryWriteRepository itineraryWriteRepository;
    private final TripCollaborationGuard collaborationGuard;
    private final TripEventPublisher events;
    private final InteractionCleanup interactionCleanup;

    public ItineraryResponse getItinerary(
            String tripId,
            String currentUserId
    ) {
        TripResponse trip = tripService.getTripById(
                tripId,
                currentUserId
        );

        List<ItineraryResponse.Day> days = new ArrayList<>();
        List<ItineraryDayResponse> itineraryDays =
                trip.getItineraryDays();

        for (int index = 0; index < itineraryDays.size(); index++) {
            ItineraryDayResponse day = itineraryDays.get(index);

            LocalDate date = day.getDate()
                    .atZone(ZONE)
                    .toLocalDate();

            ItineraryResponse.Day responseDay =
                    new ItineraryResponse.Day(
                            day.getId(),
                            index + 1,
                            date,
                            sortedItems(day.getItems())
                    );

            days.add(responseDay);
        }

        return new ItineraryResponse(
                trip.getId(),
                ZONE.getId(),
                days
        );
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ItineraryItemResponse createItem(
            String tripId,
            String dayId,
            String currentUserId,
            CreateItineraryItemRequest request
    ) {
        ObjectId parsedTripId = parseId(tripId);
        ObjectId parsedDayId = parseId(dayId);
        ObjectId actorId = parseId(currentUserId);

        requireWritableMember(parsedTripId, actorId);
        collaborationGuard.acquire(parsedTripId);

        // Organizer và Member được thêm hoạt động.
        TripMember membership = tripMemberService.requireMember(
                parsedTripId,
                actorId
        );

        if (membership.getRole() != TripMember.TripRole.ORGANIZER
                && membership.getRole() != TripMember.TripRole.MEMBER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn chỉ có quyền xem lịch trình"
            );
        }

        Trip trip = tripRepository.findById(parsedTripId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi"
                ));

        List<ItineraryDay> days = trip.getItineraryDays();

        if (days == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Chuyến đi chưa có ngày lịch trình"
            );
        }

        // Tìm trong chính Trip này để tránh dùng ngày của Trip khác.
        ItineraryDay day = days.stream()
                .filter(value -> parsedDayId.equals(value.getId()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy ngày trong chuyến đi"
                ));

        ItinerarySchedule.TimeRange candidate =
                itinerarySchedule.resolveTimeRange(
                        day.getDate(),
                        trip.getEndDate(),
                        request.startTime(),
                        request.endTime()
                );

        itinerarySchedule.validateNoOverlap(
                days,
                trip.getEndDate(),
                candidate,
                null
        );

        Instant now = Instant.now();

        ItineraryItem item = new ItineraryItem();
        item.setId(new ObjectId());
        item.setTitle(request.title().strip());
        item.setStartTime(request.startTime());
        item.setEndTime(request.endTime());
        item.setNote(request.note() == null ? "" : request.note());
        item.setVersion(1L);
        item.setUpdatedAt(now);

        List<ItineraryItem> items = new ArrayList<>(
                day.getItems() == null ? List.of() : day.getItems()
        );

        items.add(item);

        // Hoạt động mới được thêm cuối danh sách để giữ thứ tự kéo-thả hiện tại.
        for (int index = 0; index < items.size(); index++) {
            items.get(index).setOrder(index + 1);
        }

        day.setItems(items);

        boolean saved = itineraryWriteRepository.saveSchedule(
                trip,
                trip.getCollaborationVersion(),
                now
        );

        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Lịch trình đã thay đổi. Vui lòng tải lại."
            );
        }

        publishItemEvent(trip, day, item, TripEvent.Action.ITEM_CREATED);
        return tripMapper.toResponse(item);
    }
    @Transactional(transactionManager = "mongoTransactionManager")
    public ItineraryItemResponse updateItem(
            String tripId,
            String itemId,
            String currentUserId,
            UpdateItineraryItemRequest request
    ) {
        ObjectId parsedTripId = parseId(tripId);
        ObjectId parsedItemId = parseId(itemId);
        ObjectId actorId = parseId(currentUserId);

        requireWritableMember(parsedTripId, actorId);
        collaborationGuard.acquire(parsedTripId);

        TripMember membership = tripMemberService.requireMember(
                parsedTripId,
                actorId
        );

        if (membership.getRole() != TripMember.TripRole.ORGANIZER
                && membership.getRole() != TripMember.TripRole.MEMBER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn chỉ có quyền xem lịch trình"
            );
        }

        Trip trip = tripRepository.findById(parsedTripId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi"
                ));

        ItemLocation location = findItemLocation(trip, parsedItemId);

        ItineraryDay day = location.day();
        ItineraryItem item = location.item();

        if (request.expectedVersion() == null
                || request.expectedVersion() < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Phải gửi phiên bản hoạt động hợp lệ"
            );
        }

        if (!request.expectedVersion().equals(item.getVersion())) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Hoạt động đã thay đổi. Vui lòng tải lại."
            );
        }

        // Trường không được gửi lên thì giữ giá trị hiện tại.
        String startTime = request.startTime() != null
                ? request.startTime()
                : item.getStartTime();

        String endTime = request.endTime() != null
                ? request.endTime()
                : item.getEndTime();

        ItinerarySchedule.TimeRange candidate =
                itinerarySchedule.resolveTimeRange(
                        day.getDate(),
                        trip.getEndDate(),
                        startTime,
                        endTime
                );

        itinerarySchedule.validateNoOverlap(
                trip.getItineraryDays(),
                trip.getEndDate(),
                candidate,
                item.getId()
        );

        Instant now = Instant.now();

        if (request.title() != null) {
            item.setTitle(request.title().strip());
        }

        if (request.note() != null) {
            item.setNote(request.note());
        }

        item.setStartTime(startTime);
        item.setEndTime(endTime);
        item.setVersion(item.getVersion() + 1);
        item.setUpdatedAt(now);

        boolean saved = itineraryWriteRepository.saveSchedule(
                trip,
                trip.getCollaborationVersion(),
                now
        );

        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Lịch trình đã thay đổi. Vui lòng tải lại."
            );
        }

        publishItemEvent(trip, day, item, TripEvent.Action.ITEM_UPDATED);
        return tripMapper.toResponse(item);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void deleteItem(
            String tripId,
            String itemId,
            String currentUserId,
            Long expectedVersion
    ) {
        ObjectId parsedTripId = parseId(tripId);
        ObjectId parsedItemId = parseId(itemId);
        ObjectId actorId = parseId(currentUserId);

        if (expectedVersion == null || expectedVersion < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Phải gửi version hoạt động hợp lệ"
            );
        }

        requireWritableMember(parsedTripId, actorId);
        collaborationGuard.acquire(parsedTripId);
        requireWritableMember(parsedTripId, actorId);

        Trip trip = tripRepository.findById(parsedTripId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi"
                ));
        ItemLocation location = findItemLocation(trip, parsedItemId);

        if (!Long.valueOf(expectedVersion).equals(location.item().getVersion())) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Hoạt động đã thay đổi. Vui lòng tải lại."
            );
        }

        List<ObjectId> removedItemIds = List.of(parsedItemId);
        interactionCleanup.deleteForItems(parsedTripId, removedItemIds);

        List<ItineraryItem> remainingItems = new ArrayList<>(
                location.day().getItems() == null ? List.of() : location.day().getItems()
        );
        remainingItems.removeIf(item -> parsedItemId.equals(item.getId()));

        Instant now = Instant.now();
        renumber(remainingItems, now);
        location.day().setItems(remainingItems);

        boolean saved = itineraryWriteRepository.saveSchedule(
                trip,
                trip.getCollaborationVersion(),
                now
        );
        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Lịch trình đã thay đổi. Vui lòng tải lại."
            );
        }

        TripEvent event = new TripEvent(
                UUID.randomUUID().toString(),
                TripEvent.EventType.ITINERARY_UPDATED,
                parsedTripId.toHexString(),
                parsedItemId.toHexString(),
                parsedItemId.toHexString(),
                TripEvent.Action.ITEM_DELETED,
                trip.getCollaborationVersion(),
                now,
                List.of(location.day().getId().toHexString()),
                List.of(),
                List.of(parsedItemId.toHexString())
        );
        events.publishAfterCommit(event);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public List<ItineraryItemResponse> reorderItems(
            String tripId,
            String dayId,
            String currentUserId,
            List<String> requestedItemIds
    ) {
        ObjectId parsedTripId = parseId(tripId);
        ObjectId parsedDayId = parseId(dayId);
        ObjectId actorId = parseId(currentUserId);

        requireWritableMember(parsedTripId, actorId);
        collaborationGuard.acquire(parsedTripId);
        requireWritableMember(parsedTripId, actorId);

        Trip trip = tripRepository.findById(parsedTripId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi"
                ));
        ItineraryDay day = findDay(trip, parsedDayId);

        List<ItineraryItem> currentItems = day.getItems() == null
                ? new ArrayList<>()
                : day.getItems();
        if (requestedItemIds == null || requestedItemIds.size() != currentItems.size()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Danh sách phải chứa đủ hoạt động trong ngày"
            );
        }

        List<ItineraryItem> reorderedItems = new ArrayList<>();
        List<ObjectId> remainingIds = new ArrayList<>();
        for (ItineraryItem item : currentItems) {
            remainingIds.add(item.getId());
        }

        for (String itemId : requestedItemIds) {
            ObjectId parsedItemId = parseId(itemId);
            if (!remainingIds.remove(parsedItemId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Danh sách có item trùng hoặc item không thuộc ngày này");
            }
            reorderedItems.add(findById(currentItems, parsedItemId));
        }

        if (!remainingIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách thiếu hoạt động trong ngày");
        }

        boolean orderChanged = false;
        for (int index = 0; index < reorderedItems.size(); index++) {
            ItineraryItem currentItem = currentItems.get(index);
            ItineraryItem requestedItem = reorderedItems.get(index);
            if (!currentItem.getId().equals(requestedItem.getId())) {
                orderChanged = true;
                break;
            }
        }

        if (!orderChanged) {
            List<ItineraryItemResponse> currentResponses = new ArrayList<>();
            for (ItineraryItem item : reorderedItems) {
                currentResponses.add(tripMapper.toResponse(item));
            }
            return currentResponses;
        }

        Instant now = Instant.now();
        renumber(reorderedItems, now);
        day.setItems(reorderedItems);

        boolean saved = itineraryWriteRepository.saveSchedule(
                trip,
                trip.getCollaborationVersion(),
                now
        );
        if (!saved) {
            throw new ItineraryConflictException(
                    "VERSION_CONFLICT",
                    "Lịch trình đã thay đổi. Vui lòng tải lại."
            );
        }

        List<String> affectedIds = new ArrayList<>();
        for (ItineraryItem item : reorderedItems) {
            affectedIds.add(item.getId().toHexString());
        }

        TripEvent event = new TripEvent(
                UUID.randomUUID().toString(),
                TripEvent.EventType.ITINERARY_UPDATED,
                parsedTripId.toHexString(),
                parsedDayId.toHexString(),
                null,
                TripEvent.Action.ITEMS_REORDERED,
                trip.getCollaborationVersion(),
                now,
                List.of(parsedDayId.toHexString()),
                affectedIds,
                List.of()
        );
        events.publishAfterCommit(event);

        List<ItineraryItemResponse> responses = new ArrayList<>();
        for (ItineraryItem item : reorderedItems) {
            responses.add(tripMapper.toResponse(item));
        }
        return responses;
    }

    private ItineraryDay findDay(Trip trip, ObjectId dayId) {
        if (trip.getItineraryDays() != null) {
            for (ItineraryDay day : trip.getItineraryDays()) {
                if (dayId.equals(day.getId())) {
                    return day;
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ngày trong chuyến đi");
    }

    private ItineraryItem findById(List<ItineraryItem> items, ObjectId itemId) {
        for (ItineraryItem item : items) {
            if (itemId.equals(item.getId())) {
                return item;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hoạt động không thuộc ngày này");
    }

    private List<ItineraryItemResponse> sortedItems(List<ItineraryItemResponse> items) {
        if (items == null) {
            return List.of();
        }
        return items.stream().sorted(Comparator.comparing(ItineraryItemResponse::getOrder,
                Comparator.nullsLast(Integer::compareTo))).toList();
    }

    private void renumber(List<ItineraryItem> items, Instant now) {
        for (int index = 0; index < items.size(); index++) {
            ItineraryItem item = items.get(index);
            int newOrder = index + 1;
            if (item.getOrder() == null || item.getOrder() != newOrder) {
                item.setOrder(newOrder);
                item.setVersion(item.getVersion() == null ? 1L : item.getVersion() + 1L);
                item.setUpdatedAt(now);
            }
        }
    }

    private void requireWritableMember(ObjectId tripId, ObjectId actorId) {
        TripMember member = tripMemberService.requireMember(tripId, actorId);
        if (member.getRole() != TripMember.TripRole.ORGANIZER && member.getRole() != TripMember.TripRole.MEMBER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem lịch trình");
        }
    }

    private void publishItemEvent(Trip trip, ItineraryDay day, ItineraryItem item,
                                 TripEvent.Action action) {
        events.publishAfterCommit(new TripEvent(
                UUID.randomUUID().toString(), TripEvent.EventType.ITINERARY_UPDATED,
                trip.getId().toHexString(), item.getId().toHexString(), item.getId().toHexString(), action,
                trip.getCollaborationVersion(), Instant.now(), List.of(day.getId().toHexString()),
                List.of(item.getId().toHexString()), List.of()));
    }
    private ObjectId parseId(String value) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "ID không hợp lệ"
            );
        }

        return new ObjectId(value);
    }
    private record ItemLocation(
            ItineraryDay day,
            ItineraryItem item
    ) {
    }

    private ItemLocation findItemLocation(
            Trip trip,
            ObjectId itemId
    ) {
        if (trip.getItineraryDays() != null) {
            for (ItineraryDay day : trip.getItineraryDays()) {
                if (day.getItems() == null) {
                    continue;
                }

                for (ItineraryItem item : day.getItems()) {
                    if (itemId.equals(item.getId())) {
                        return new ItemLocation(day, item);
                    }
                }
            }
        }

        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Không tìm thấy hoạt động trong chuyến đi"
        );
    }
}
