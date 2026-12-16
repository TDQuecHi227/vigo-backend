package com.vigo_be.modules.itinerary.service;

import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import com.vigo_be.modules.interaction.service.contract.PlaceLookup;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.util.Comparator;
import com.vigo_be.modules.itinerary.dto.response.ItemDeletionPreviewResponse;
import com.vigo_be.modules.itinerary.dto.response.ItineraryResponse;
import com.vigo_be.modules.trip.dto.response.ItineraryDayResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.service.TripService;
import com.vigo_be.modules.trip.service.TripDataCleanup;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.vigo_be.modules.itinerary.dto.request.CreateItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.MoveItineraryItemRequest;
import com.vigo_be.modules.itinerary.dto.request.ReorderItineraryItemsRequest;
import com.vigo_be.modules.trip.dto.response.ItineraryItemResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.repository.TripItineraryWriteRepository;
import com.vigo_be.modules.trip.repository.TripMemberRepository;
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
        private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
        private final TripService tripService;
        private final TripRepository tripRepository;
        private final TripMemberRepository tripMemberRepository;
        private final TripMemberService tripMemberService;
        private final TripMapper tripMapper;
        private final ItinerarySchedule itinerarySchedule;
        private final TripItineraryWriteRepository itineraryWriteRepository;
        private final TripCollaborationGuard collaborationGuard;
        private final TripEventPublisher events;
        private final InteractionCleanup interactionCleanup;
        private final TripDataCleanup tripDataCleanup;
        private final ItineraryPreviewTokenService previewTokenService;
        private final PlaceLookup placeLookup;

        public ItineraryResponse getItinerary(
                        String tripId,
                        String currentUserId) {
                TripResponse trip = tripService.getTripById(
                                tripId,
                                currentUserId);

                List<ItineraryResponse.Day> days = new ArrayList<>();
                List<ItineraryDayResponse> itineraryDays = trip.getItineraryDays();

                for (int index = 0; index < itineraryDays.size(); index++) {
                        ItineraryDayResponse day = itineraryDays.get(index);

                        LocalDate date = day.getDate()
                                        .atZone(ZONE)
                                        .toLocalDate();

                        ItineraryResponse.Day responseDay = new ItineraryResponse.Day(
                                        day.getId(),
                                        index + 1,
                                        date,
                                        day.getItems());

                        days.add(responseDay);
                }

                return new ItineraryResponse(
                                trip.getId(),
                                ZONE.getId(),
                                trip.getCollaborationVersion(),
                                days);
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public ItineraryItemResponse createItem(
                        String tripId,
                        String dayId,
                        String currentUserId,
                        CreateItineraryItemRequest request) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedDayId = parseId(dayId);
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);

                // Organizer và Member được thêm hoạt động.
                TripMember membership = tripMemberService.requireMember(
                                parsedTripId,
                                actorId);

                if (membership.getRole() != TripMember.TripRole.ORGANIZER
                                && membership.getRole() != TripMember.TripRole.MEMBER) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Bạn chỉ có quyền xem lịch trình");
                }

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                List<ItineraryDay> days = trip.getItineraryDays();

                if (days == null) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Chuyến đi chưa có ngày lịch trình");
                }

                // Tìm trong chính Trip này để tránh dùng ngày của Trip khác.
                ItineraryDay day = days.stream()
                                .filter(value -> parsedDayId.equals(value.getId()))
                                .findFirst()
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy ngày trong chuyến đi"));

                ItinerarySchedule.TimeRange candidate = itinerarySchedule.resolveTimeRange(
                                day.getDate(),
                                trip.getEndDate(),
                                request.startTime(),
                                request.endTime());

                boolean isFlexible = Boolean.TRUE.equals(request.flexible());

                itinerarySchedule.validateNoOverlap(
                                days,
                                trip.getEndDate(),
                                candidate,
                                null,
                                isFlexible);

                Instant now = Instant.now();

                ItineraryItem item = new ItineraryItem();
                item.setId(new ObjectId());
                item.setTitle(request.title().strip());
                item.setStartTime(request.startTime());
                item.setEndTime(request.endTime());
                item.setNote(request.note() == null ? "" : request.note());
                if (request.category() != null) {
                        item.setCategory(request.category());
                }
                if (request.placeId() != null && !request.placeId().isBlank()) {
                        ObjectId parsedPlaceId = parseId(request.placeId().strip());
                        placeLookup.requireSelectedPlace(parsedPlaceId);
                        item.setPlaceId(parsedPlaceId);
                }
                item.setFlexible(isFlexible);
                item.setVersion(1L);
                item.setUpdatedAt(now);

                List<ItineraryItem> items = new ArrayList<>(
                                day.getItems() == null ? List.of() : day.getItems());

                items.add(item);

                // HH:mm có định dạng cố định nên có thể sắp xếp theo chuỗi.
                items.sort(Comparator.comparing(ItineraryItem::getStartTime));

                for (int index = 0; index < items.size(); index++) {
                        items.get(index).setOrder(index + 1);
                }

                day.setItems(items);

                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_CREATED, actorId);
                return tripMapper.toResponse(item);
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public ItineraryItemResponse updateItem(
                        String tripId,
                        String itemId,
                        String currentUserId,
                        UpdateItineraryItemRequest request) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedItemId = parseId(itemId);
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);

                TripMember membership = tripMemberService.requireMember(
                                parsedTripId,
                                actorId);

                if (membership.getRole() != TripMember.TripRole.ORGANIZER
                                && membership.getRole() != TripMember.TripRole.MEMBER) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Bạn chỉ có quyền xem lịch trình");
                }

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                ItemLocation location = findItemLocation(trip, parsedItemId);

                ItineraryDay day = location.day();
                ItineraryItem item = location.item();

                if (request.expectedVersion() == null
                                || request.expectedVersion() < 1) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Phải gửi phiên bản hoạt động hợp lệ");
                }

                if (!request.expectedVersion().equals(item.getVersion())) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Hoạt động đã thay đổi. Vui lòng tải lại.");
                }

                // Trường không được gửi lên thì giữ giá trị hiện tại.
                String startTime = request.startTime() != null
                                ? request.startTime()
                                : item.getStartTime();

                String endTime = request.endTime() != null
                                ? request.endTime()
                                : item.getEndTime();

                ItinerarySchedule.TimeRange candidate = itinerarySchedule.resolveTimeRange(
                                day.getDate(),
                                trip.getEndDate(),
                                startTime,
                                endTime);

                boolean isFlexible = request.flexible() != null
                                ? Boolean.TRUE.equals(request.flexible())
                                : Boolean.TRUE.equals(item.getFlexible());

                itinerarySchedule.validateNoOverlap(
                                trip.getItineraryDays(),
                                trip.getEndDate(),
                                candidate,
                                item.getId(),
                                isFlexible);

                Instant now = Instant.now();

                if (request.title() != null) {
                        item.setTitle(request.title().strip());
                }

                if (request.note() != null) {
                        item.setNote(request.note());
                }

                if (request.category() != null) {
                        item.setCategory(request.category());
                }

                if (request.placeId() != null && !request.placeId().isBlank()) {
                        ObjectId parsedPlaceId = parseId(request.placeId().strip());
                        placeLookup.requireSelectedPlace(parsedPlaceId);
                        item.setPlaceId(parsedPlaceId);
                }

                item.setStartTime(startTime);
                item.setEndTime(endTime);
                item.setFlexible(isFlexible);
                item.setVersion(item.getVersion() + 1);
                item.setUpdatedAt(now);

                List<ItineraryItem> items = new ArrayList<>(day.getItems());

                items.sort(Comparator.comparing(ItineraryItem::getStartTime));

                for (int index = 0; index < items.size(); index++) {
                        items.get(index).setOrder(index + 1);
                }

                day.setItems(items);

                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_UPDATED, actorId);
                return tripMapper.toResponse(item);
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public ItineraryItemResponse removePlace(
                        String tripId,
                        String itemId,
                        Long expectedVersion,
                        String currentUserId) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedItemId = parseId(itemId);
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);

                TripMember member = tripMemberRepository.findByTripIdAndUserId(parsedTripId, actorId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "Bạn không có quyền truy cập chuyến đi này"));

                if (member.getRole() != TripMember.TripRole.ORGANIZER
                                && member.getRole() != TripMember.TripRole.MEMBER) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Bạn chỉ có quyền xem lịch trình");
                }

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                ItemLocation location = findItemLocation(trip, parsedItemId);
                ItineraryDay day = location.day();
                ItineraryItem item = location.item();

                if (expectedVersion != null && !expectedVersion.equals(item.getVersion())) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Hoạt động đã thay đổi. Vui lòng tải lại.");
                }

                if (item.getPlaceId() == null) {
                        return tripMapper.toResponse(item);
                }

                Instant now = Instant.now();
                long currentVersion = item.getVersion() == null ? 1L : item.getVersion();
                item.setPlaceId(null);
                item.setVersion(currentVersion + 1L);
                item.setUpdatedAt(now);

                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_UPDATED, actorId);
                return tripMapper.toResponse(item);
        }

        public ItemDeletionPreviewResponse previewItemDeletion(
                        String tripId,
                        String itemId,
                        String currentUserId) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedItemId = parseId(itemId);
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                ItemLocation location = findItemLocation(trip, parsedItemId);
                ItineraryItem item = location.item();

                InteractionCleanupPreview cleanupPreview = interactionCleanup.previewForItems(
                                parsedTripId,
                                List.of(parsedItemId));

                long voteCount = cleanupPreview.getVoteCount();
                long commentCount = cleanupPreview.getCommentCount();
                long itemVersion = item.getVersion() == null ? 1L : item.getVersion();
                long collaborationVersion = trip.getCollaborationVersion() == null ? 0L
                                : trip.getCollaborationVersion();
                Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));

                String previewToken = previewTokenService.generateItemDeletionToken(
                                actorId.toHexString(),
                                trip.getId().toHexString(),
                                item.getId().toHexString(),
                                itemVersion,
                                collaborationVersion,
                                voteCount,
                                commentCount,
                                expiresAt);

                return new ItemDeletionPreviewResponse(
                                item.getId().toHexString(),
                                itemVersion,
                                voteCount,
                                commentCount,
                                collaborationVersion,
                                previewToken,
                                expiresAt);
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public void deleteItem(
                        String tripId,
                        String itemId,
                        String previewToken,
                        String currentUserId) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedItemId = parseId(itemId);
                ObjectId actorId = parseId(currentUserId);

                ItineraryPreviewTokenService.ItemDeletionClaims claims = previewTokenService
                                .parseAndVerifyItemDeletionToken(previewToken);

                if (!claims.actorId().equals(actorId.toHexString())) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Token xác nhận không thuộc về người dùng hiện tại");
                }

                if (!claims.tripId().equals(parsedTripId.toHexString())
                                || !claims.itemId().equals(parsedItemId.toHexString())) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Token xác nhận không khớp với chuyến đi hoặc hoạt động");
                }

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                long expectedCollaborationVersion = claims.collaborationVersion() + 1;
                if (trip.getCollaborationVersion() == null
                                || trip.getCollaborationVersion() != expectedCollaborationVersion) {
                        throw new ItineraryConflictException(
                                        "PREVIEW_STALE",
                                        "Chuyến đi đã thay đổi sau khi preview. Vui lòng tải lại preview mới.");
                }

                ItemLocation location;
                try {
                        location = findItemLocation(trip, parsedItemId);
                } catch (ResponseStatusException ex) {
                        throw new ItineraryConflictException(
                                        "PREVIEW_STALE",
                                        "Hoạt động đã bị xóa trước đó. Vui lòng tải lại.");
                }

                ItineraryItem item = location.item();
                ItineraryDay day = location.day();

                long currentItemVersion = item.getVersion() == null ? 1L : item.getVersion();
                if (currentItemVersion != claims.itemVersion()) {
                        throw new ItineraryConflictException(
                                        "PREVIEW_STALE",
                                        "Hoạt động đã thay đổi sau khi preview. Vui lòng tải lại preview mới.");
                }

                InteractionCleanupPreview currentPreview = interactionCleanup.previewForItems(
                                parsedTripId,
                                List.of(parsedItemId));
                if (currentPreview.getVoteCount() != claims.voteCount()
                                || currentPreview.getCommentCount() != claims.commentCount()) {
                        throw new ItineraryConflictException(
                                        "PREVIEW_STALE",
                                        "Số lượng tương tác đã thay đổi sau khi preview. Vui lòng tải lại preview mới.");
                }

                // Xóa cascade dữ liệu Interaction trong cùng transaction
                interactionCleanup.deleteForItems(parsedTripId, List.of(parsedItemId));
                tripDataCleanup.deleteForItems(parsedTripId, List.of(parsedItemId));

                List<ItineraryItem> items = new ArrayList<>(day.getItems());
                items.removeIf(i -> parsedItemId.equals(i.getId()));

                for (int index = 0; index < items.size(); index++) {
                        items.get(index).setOrder(index + 1);
                }

                day.setItems(items);

                Instant now = Instant.now();
                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                events.publishAfterCommit(new TripEvent(
                                UUID.randomUUID().toString(),
                                TripEvent.EventType.ITINERARY_UPDATED,
                                trip.getId().toHexString(),
                                item.getId().toHexString(),
                                item.getId().toHexString(),
                                TripEvent.Action.ITEM_DELETED,
                                currentItemVersion,
                                now,
                                List.of(day.getId().toHexString()),
                                List.of(),
                                List.of(item.getId().toHexString()), null, actorId.toHexString()));
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public List<ItineraryItemResponse> reorderItems(
                        String tripId,
                        String dayId,
                        String currentUserId,
                        ReorderItineraryItemsRequest request) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedDayId = parseId(dayId);
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);
                requireWritableMember(parsedTripId, actorId);

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                List<ItineraryDay> days = trip.getItineraryDays();
                if (days == null) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Chuyến đi chưa có ngày lịch trình");
                }

                ItineraryDay day = days.stream()
                                .filter(value -> parsedDayId.equals(value.getId()))
                                .findFirst()
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy ngày trong chuyến đi"));

                List<ItineraryItem> currentItems = day.getItems() == null ? List.of() : day.getItems();
                List<ItineraryItem> oldOrdered = currentItems.stream()
                                .sorted(Comparator
                                                .comparing((ItineraryItem it) -> it.getOrder() == null ? Integer.MAX_VALUE : it.getOrder())
                                                .thenComparing(it -> it.getStartTime() == null ? "" : it.getStartTime()))
                                .toList();

                List<String> requestedIds = request.getItemIds();
                Set<String> uniqueRequested = new LinkedHashSet<>(requestedIds);

                if (uniqueRequested.size() != requestedIds.size()
                                || requestedIds.size() != currentItems.size()) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Danh sách itemIds không khớp với số lượng hoạt động trong ngày");
                }

                Map<String, ItineraryItem> itemsById = new HashMap<>();
                for (ItineraryItem item : currentItems) {
                        itemsById.put(item.getId().toHexString(), item);
                }

                Instant now = Instant.now();
                List<ItineraryItem> reordered = new ArrayList<>(currentItems.size());
                for (int index = 0; index < requestedIds.size(); index++) {
                        String idHex = requestedIds.get(index);
                        ItineraryItem item = itemsById.get(idHex);
                        if (item == null) {
                                throw new ResponseStatusException(
                                                HttpStatus.BAD_REQUEST,
                                                "Hoạt động không thuộc ngày đã chọn: " + idHex);
                        }
                        item.setOrder(index + 1);
                        item.setUpdatedAt(now);
                        reordered.add(item);
                }

                Set<ObjectId> timeChangedIds = itinerarySchedule.recalculateTimesAfterReorder(
                                oldOrdered,
                                reordered,
                                day.getDate(),
                                trip.getEndDate(),
                                days,
                                day.getId());
                for (ItineraryItem item : reordered) {
                        if (item.getId() != null && timeChangedIds.contains(item.getId())) {
                                item.setVersion((item.getVersion() == null ? 1L : item.getVersion()) + 1);
                        }
                }

                day.setItems(reordered);

                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                long eventVersion = trip.getCollaborationVersion() != null && trip.getCollaborationVersion() >= 1
                                ? trip.getCollaborationVersion()
                                : 1L;
                events.publishAfterCommit(new TripEvent(
                                UUID.randomUUID().toString(),
                                TripEvent.EventType.ITINERARY_UPDATED,
                                trip.getId().toHexString(),
                                day.getId().toHexString(),
                                null,
                                TripEvent.Action.ITEMS_REORDERED,
                                eventVersion,
                                now,
                                List.of(day.getId().toHexString()),
                                requestedIds,
                                List.of()));

                return reordered.stream().map(tripMapper::toResponse).toList();
        }

        @Transactional(transactionManager = "mongoTransactionManager")
        public ItineraryItemResponse moveItem(
                        String tripId,
                        String itemId,
                        String currentUserId,
                        MoveItineraryItemRequest request) {
                ObjectId parsedTripId = parseId(tripId);
                ObjectId parsedItemId = parseId(itemId);
                ObjectId parsedTargetDayId = parseId(request.targetDayId());
                ObjectId actorId = parseId(currentUserId);

                requireWritableMember(parsedTripId, actorId);
                collaborationGuard.acquire(parsedTripId);
                requireWritableMember(parsedTripId, actorId);

                Trip trip = tripRepository.findById(parsedTripId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy chuyến đi"));

                ItemLocation source = findItemLocation(trip, parsedItemId);
                ItineraryDay sourceDay = source.day();
                ItineraryItem item = source.item();

                if (request.expectedVersion() == null || !request.expectedVersion().equals(item.getVersion())) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Hoạt động đã thay đổi. Vui lòng tải lại.");
                }

                ItineraryDay targetDay = trip.getItineraryDays().stream()
                                .filter(d -> parsedTargetDayId.equals(d.getId()))
                                .findFirst()
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy ngày đích trong chuyến đi"));

                boolean sameDay = sourceDay.getId().equals(targetDay.getId());
                if (!sameDay) {
                        ItinerarySchedule.TimeRange candidate = itinerarySchedule.resolveTimeRange(
                                        targetDay.getDate(),
                                        trip.getEndDate(),
                                        item.getStartTime(),
                                        item.getEndTime());

                        itinerarySchedule.validateNoOverlap(
                                        trip.getItineraryDays(),
                                        trip.getEndDate(),
                                        candidate,
                                        item.getId(),
                                        Boolean.TRUE.equals(item.getFlexible()));
                }

                Instant now = Instant.now();
                List<ItineraryItem> sourceItems = new ArrayList<>(
                                sourceDay.getItems() == null ? List.of() : sourceDay.getItems());
                sourceItems.removeIf(i -> parsedItemId.equals(i.getId()));
                for (int index = 0; index < sourceItems.size(); index++) {
                        sourceItems.get(index).setOrder(index + 1);
                }
                sourceDay.setItems(sourceItems);

                List<ItineraryItem> targetItems = sameDay
                                ? sourceItems
                                : new ArrayList<>(targetDay.getItems() == null ? List.of() : targetDay.getItems());

                int insertIndex = request.targetOrder() == null
                                ? targetItems.size()
                                : Math.max(0, Math.min(request.targetOrder() - 1, targetItems.size()));

                item.setVersion((item.getVersion() == null ? 1L : item.getVersion()) + 1);
                item.setUpdatedAt(now);
                targetItems.add(insertIndex, item);

                if (!sameDay) {
                        targetItems.sort(Comparator.comparing(
                                        it -> it.getStartTime() == null ? "" : it.getStartTime()));
                }

                for (int index = 0; index < targetItems.size(); index++) {
                        targetItems.get(index).setOrder(index + 1);
                }
                targetDay.setItems(targetItems);

                boolean saved = itineraryWriteRepository.saveSchedule(
                                trip,
                                trip.getCollaborationVersion(),
                                now);

                if (!saved) {
                        throw new ItineraryConflictException(
                                        "VERSION_CONFLICT",
                                        "Lịch trình đã thay đổi. Vui lòng tải lại.");
                }

                Set<String> affectedDays = new HashSet<>();
                affectedDays.add(sourceDay.getId().toHexString());
                affectedDays.add(targetDay.getId().toHexString());

                long eventVersion = trip.getCollaborationVersion() != null && trip.getCollaborationVersion() >= 1
                                ? trip.getCollaborationVersion()
                                : 1L;
                events.publishAfterCommit(new TripEvent(
                                UUID.randomUUID().toString(),
                                TripEvent.EventType.ITINERARY_UPDATED,
                                trip.getId().toHexString(),
                                item.getId().toHexString(),
                                item.getId().toHexString(),
                                TripEvent.Action.ITEMS_REORDERED,
                                eventVersion,
                                now,
                                List.copyOf(affectedDays),
                                List.of(item.getId().toHexString()),
                                List.of()));

                return tripMapper.toResponse(item);
        }

        private void requireWritableMember(ObjectId tripId, ObjectId actorId) {
                TripMember member = tripMemberService.requireMember(tripId, actorId);
                if (member.getRole() != TripMember.TripRole.ORGANIZER
                                && member.getRole() != TripMember.TripRole.MEMBER) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem lịch trình");
                }
        }

        private void publishItemEvent(Trip trip, ItineraryDay day, ItineraryItem item,
                        TripEvent.Action action, ObjectId actorId) {
                events.publishAfterCommit(new TripEvent(
                                UUID.randomUUID().toString(), TripEvent.EventType.ITINERARY_UPDATED,
                                trip.getId().toHexString(), item.getId().toHexString(), item.getId().toHexString(),
                                action,
                                item.getVersion(), Instant.now(), List.of(day.getId().toHexString()),
                                List.of(item.getId().toHexString()), List.of(), null, actorId.toHexString()));
        }

        private ObjectId parseId(String value) {
                if (value == null || !ObjectId.isValid(value)) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "ID không hợp lệ");
                }

                return new ObjectId(value);
        }

        private record ItemLocation(
                        ItineraryDay day,
                        ItineraryItem item) {
        }

        private ItemLocation findItemLocation(
                        Trip trip,
                        ObjectId itemId) {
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
                                "Không tìm thấy hoạt động trong chuyến đi");
        }
}
