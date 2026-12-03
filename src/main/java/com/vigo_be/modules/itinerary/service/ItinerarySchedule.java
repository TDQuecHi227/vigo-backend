package com.vigo_be.modules.itinerary.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.itinerary.exception.ItineraryConflictException;

@Component
public class ItinerarySchedule {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public List<ItineraryDay> createDays(
            Instant startDate,
            Instant endDate) {
        if (startDate == null || endDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày đi và ngày về là bắt buộc");
        }

        if (endDate.isBefore(startDate)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày về phải bằng hoặc sau ngày đi");
        }

        LocalDate firstDay = startDate.atZone(ZONE).toLocalDate();
        LocalDate lastDay = endDate.atZone(ZONE).toLocalDate();

        List<ItineraryDay> days = new ArrayList<>();

        for (LocalDate current = firstDay; !current.isAfter(lastDay); current = current.plusDays(1)) {

            ItineraryDay day = new ItineraryDay();
            day.setId(new ObjectId());
            day.setDate(current.atStartOfDay(ZONE).toInstant());
            day.setItems(new ArrayList<>());

            days.add(day);
        }

        return days;
    }

    public List<ItineraryDay> rebaseDays(
            List<ItineraryDay> existingDays,
            Instant newStartDate,
            Instant newEndDate) {
        if (existingDays == null || existingDays.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Chuyến đi chưa có ngày lịch trình");
        }

        // Tạo khung ngày mới theo múi giờ Asia/Ho_Chi_Minh.
        List<ItineraryDay> newDays = createDays(
                newStartDate,
                newEndDate);

        // Rút ngắn cần luồng preview và xác nhận riêng.
        if (newDays.size() < existingDays.size()) {
            throw new ItineraryConflictException(
                    "CONFIRMATION_REQUIRED",
                    "Rút ngắn chuyến đi có thể làm mất hoạt động. Vui lòng sử dụng API preview và xác nhận đổi khoảng ngày.");
        }

        // Ghép ngày cũ vào ngày mới theo vị trí trong chuyến đi.
        for (int index = 0; index < existingDays.size(); index++) {
            ItineraryDay oldDay = existingDays.get(index);
            ItineraryDay newDay = newDays.get(index);

            newDay.setId(oldDay.getId());

            newDay.setItems(new ArrayList<>(
                    oldDay.getItems() == null
                            ? List.of()
                            : oldDay.getItems()));
        }

        // Kiểm tra toàn bộ hoạt động theo khoảng ngày mới.
        for (ItineraryDay day : newDays) {
            for (ItineraryItem item : day.getItems()) {
                TimeRange candidate = resolveTimeRange(
                        day.getDate(),
                        newEndDate,
                        item.getStartTime(),
                        item.getEndTime());

                if (Boolean.TRUE.equals(item.getFlexible())) {
                    continue;
                }

                validateNoOverlap(
                        newDays,
                        newEndDate,
                        candidate,
                        item.getId(),
                        false);
            }
        }

        return newDays;
    }

    public record TimeRange(
            LocalDateTime start,
            LocalDateTime end) {
    }

    public TimeRange resolveTimeRange(
            Instant dayDate,
            Instant tripEndDate,
            String startTime,
            String endTime) {
        if (dayDate == null || tripEndDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Thiếu ngày hoạt động hoặc ngày về");
        }

        LocalDate date = dayDate.atZone(ZONE).toLocalDate();
        LocalDate lastDay = tripEndDate.atZone(ZONE).toLocalDate();

        LocalTime start = parseTime(startTime);
        LocalTime end = parseTime(endTime);

        if (start.equals(end)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Giờ bắt đầu và kết thúc không được bằng nhau");
        }

        LocalDateTime startDateTime = date.atTime(start);
        LocalDateTime endDateTime = date.atTime(end);

        // Giờ kết thúc nhỏ hơn giờ bắt đầu: kết thúc ngày hôm sau.
        if (end.isBefore(start)) {
            endDateTime = endDateTime.plusDays(1);
        }

        if (endDateTime.toLocalDate().isAfter(lastDay)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Hoạt động không được kết thúc sau ngày về");
        }

        return new TimeRange(startDateTime, endDateTime);
    }

    private LocalTime parseTime(String value) {
        if (value == null
                || !value.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Giờ phải có định dạng HH:mm");
        }

        return LocalTime.parse(value);
    }

    public void validateNoOverlap(
            List<ItineraryDay> days,
            Instant tripEndDate,
            TimeRange candidate,
            ObjectId ignoredItemId) {
        validateNoOverlap(days, tripEndDate, candidate, ignoredItemId, false);
    }

    public void validateNoOverlap(
        List<ItineraryDay> days,
        Instant tripEndDate,
        TimeRange candidate,
        ObjectId ignoredItemId,
        boolean candidateFlexible
    ) {
        if (candidateFlexible) {
            return;
        }

        for (ItineraryDay day : days) {
            if (day.getItems() == null) {
                continue;
            }

            for (ItineraryItem item : day.getItems()) {

                // Khi sửa hoạt động, bỏ qua chính hoạt động đó.
                if (ignoredItemId != null
                        && ignoredItemId.equals(item.getId())) {
                    continue;
                }

                // Hoạt động linh hoạt (lưu trú, thuê xe, tách nhóm) không chặn trùng giờ.
                if (Boolean.TRUE.equals(item.getFlexible())) {
                    continue;
                }

                TimeRange existing = resolveTimeRange(
                        day.getDate(),
                        tripEndDate,
                        item.getStartTime(),
                        item.getEndTime()
                );

                boolean overlaps =
                        candidate.start().isBefore(existing.end())
                        && existing.start().isBefore(candidate.end());

                if (overlaps) { 
                    throw new ItineraryConflictException(
                            "SCHEDULE_OVERLAP",
                            "Thời gian bị trùng với hoạt động: "
                                    + item.getTitle()
                    );
                }
            }
        }
    }

    /**
     * Tính lại khung giờ cho các hoạt động cố định sau khi kéo-thả đổi thứ tự trong ngày:
     * giữ nguyên thời lượng từng hoạt động và khoảng nghỉ giữa các chặng; fallback hoán đổi slot nếu chạm biên.
     */
    public Set<ObjectId> recalculateTimesAfterReorder(
            List<ItineraryItem> oldOrderedItems,
            List<ItineraryItem> newOrderedItems,
            Instant dayDate,
            Instant tripEndDate,
            List<ItineraryDay> allDays,
            ObjectId currentDayId
    ) {
        Set<ObjectId> changedIds = new HashSet<>();
        if (oldOrderedItems == null || newOrderedItems == null) {
            return changedIds;
        }

        List<ItineraryItem> oldFixed = oldOrderedItems.stream()
                .filter(it -> !Boolean.TRUE.equals(it.getFlexible()) && isValidHhMm(it.getStartTime()) && isValidHhMm(it.getEndTime()))
                .toList();
        List<ItineraryItem> newFixed = newOrderedItems.stream()
                .filter(it -> !Boolean.TRUE.equals(it.getFlexible()) && isValidHhMm(it.getStartTime()) && isValidHhMm(it.getEndTime()))
                .toList();

        if (oldFixed.size() < 2 || oldFixed.size() != newFixed.size()) {
            return changedIds;
        }

        List<String> origStarts = oldFixed.stream().map(ItineraryItem::getStartTime).toList();
        List<String> origEnds = oldFixed.stream().map(ItineraryItem::getEndTime).toList();

        int[] oldStartMins = new int[oldFixed.size()];
        int[] oldEndMins = new int[oldFixed.size()];
        for (int i = 0; i < oldFixed.size(); i++) {
            oldStartMins[i] = toMinutes(origStarts.get(i));
            int e = toMinutes(origEnds.get(i));
            oldEndMins[i] = e > oldStartMins[i] ? e : e + 1440;
        }

        int[] gaps = new int[oldFixed.size() - 1];
        for (int i = 0; i < oldFixed.size() - 1; i++) {
            gaps[i] = Math.max(0, oldStartMins[i + 1] - oldEndMins[i]);
        }

        String[] computedStarts = new String[newFixed.size()];
        String[] computedEnds = new String[newFixed.size()];
        boolean useFallback = false;

        int cursor = oldStartMins[0];
        for (int i = 0; i < newFixed.size(); i++) {
            ItineraryItem item = newFixed.get(i);
            int s = toMinutes(item.getStartTime());
            int e = toMinutes(item.getEndTime());
            int duration = e > s ? (e - s) : (e + 1440 - s);

            if (cursor >= 1440) {
                useFallback = true;
                break;
            }
            int newEnd = cursor + duration;
            computedStarts[i] = formatMinutes(cursor);
            computedEnds[i] = formatMinutes(newEnd % 1440);

            if (i < gaps.length) {
                cursor = newEnd + gaps[i];
            }
        }

        if (!useFallback && dayDate != null && tripEndDate != null) {
            try {
                for (int i = 0; i < newFixed.size(); i++) {
                    TimeRange range = resolveTimeRange(dayDate, tripEndDate, computedStarts[i], computedEnds[i]);
                    if (allDays != null) {
                        for (ItineraryDay otherDay : allDays) {
                            if (Objects.equals(otherDay.getId(), currentDayId) || otherDay.getItems() == null) {
                                continue;
                            }
                            for (ItineraryItem otherItem : otherDay.getItems()) {
                                if (Boolean.TRUE.equals(otherItem.getFlexible())
                                        || !isValidHhMm(otherItem.getStartTime())
                                        || !isValidHhMm(otherItem.getEndTime())) {
                                    continue;
                                }
                                TimeRange existing = resolveTimeRange(
                                        otherDay.getDate(),
                                        tripEndDate,
                                        otherItem.getStartTime(),
                                        otherItem.getEndTime()
                                );
                                if (range.start().isBefore(existing.end()) && existing.start().isBefore(range.end())) {
                                    useFallback = true;
                                    break;
                                }
                            }
                            if (useFallback) break;
                        }
                    }
                    if (useFallback) break;
                }
            } catch (RuntimeException ex) {
                useFallback = true;
            }
        }

        for (int i = 0; i < newFixed.size(); i++) {
            ItineraryItem item = newFixed.get(i);
            String targetStart = useFallback ? origStarts.get(i) : computedStarts[i];
            String targetEnd = useFallback ? origEnds.get(i) : computedEnds[i];

            if (!Objects.equals(item.getStartTime(), targetStart)
                    || !Objects.equals(item.getEndTime(), targetEnd)) {
                item.setStartTime(targetStart);
                item.setEndTime(targetEnd);
                if (item.getId() != null) {
                    changedIds.add(item.getId());
                }
            }
        }

        return changedIds;
    }

    private boolean isValidHhMm(String value) {
        return value != null && value.matches("([01][0-9]|2[0-3]):[0-5][0-9]");
    }

    private int toMinutes(String hhmm) {
        LocalTime time = LocalTime.parse(hhmm);
        return time.getHour() * 60 + time.getMinute();
    }

    private String formatMinutes(int totalMinutes) {
        int normalized = ((totalMinutes % 1440) + 1440) % 1440;
        return String.format("%02d:%02d", normalized / 60, normalized % 60);
    }
}