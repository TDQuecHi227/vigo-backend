package com.vigo_be.modules.itinerary.service;

import com.vigo_be.modules.interaction.service.contract.TripCollaborationGuard;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanup;
import com.vigo_be.modules.interaction.service.contract.InteractionCleanupPreview;
import com.vigo_be.infrastructure.sse.TripEventPublisher;
import com.vigo_be.infrastructure.sse.TripEvent;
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
        private final ItineraryPreviewTokenService previewTokenService;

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

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_CREATED);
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

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_UPDATED);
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

                publishItemEvent(trip, day, item, TripEvent.Action.ITEM_UPDATED);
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
                                List.of(item.getId().toHexString())));
        }

        private void requireWritableMember(ObjectId tripId, ObjectId actorId) {
                TripMember member = tripMemberService.requireMember(tripId, actorId);
                if (member.getRole() != TripMember.TripRole.ORGANIZER
                                && member.getRole() != TripMember.TripRole.MEMBER) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem lịch trình");
                }
        }

        private void publishItemEvent(Trip trip, ItineraryDay day, ItineraryItem item,
                        TripEvent.Action action) {
                events.publishAfterCommit(new TripEvent(
                                UUID.randomUUID().toString(), TripEvent.EventType.ITINERARY_UPDATED,
                                trip.getId().toHexString(), item.getId().toHexString(), item.getId().toHexString(),
                                action,
                                item.getVersion(), Instant.now(), List.of(day.getId().toHexString()),
                                List.of(item.getId().toHexString()), List.of()));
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
