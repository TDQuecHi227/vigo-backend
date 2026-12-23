package com.vigo_be.modules.template.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.vigo_be.modules.itinerary.service.ItinerarySchedule;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.template.dto.request.CreateTripFromTemplateRequest;
import com.vigo_be.modules.template.dto.request.SaveItineraryTemplateRequest;
import com.vigo_be.modules.template.dto.response.ItineraryTemplateResponse;
import com.vigo_be.modules.template.model.ItineraryTemplate;
import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateActivity;
import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateDay;
import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateStatus;
import com.vigo_be.modules.template.repository.ItineraryTemplateRepository;
import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.embedded.ItineraryDay;
import com.vigo_be.modules.trip.model.embedded.ItineraryItem;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripMapper;
import com.vigo_be.modules.trip.service.TripService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ItineraryTemplateService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_PAGE_SIZE = 50;
    private final ItineraryTemplateRepository templateRepository;
    private final TripService trips;
    private final TripRepository tripRepository;
    private final TripMapper tripMapper;
    private final ItinerarySchedule itinerarySchedule;
    private final PlaceRepository places;

    public Page<ItineraryTemplateResponse> searchPublished(
            String destination,
            Integer minDays,
            Integer maxDays,
            BigDecimal minBudget,
            BigDecimal maxBudget,
            String activity,
            String tag,
            int page,
            int size
    ) {
        Pageable pageable = pageRequest(page, size, Sort.by(Sort.Direction.DESC, "publishedAt"));
        validateSearchFilters(minDays, maxDays, minBudget, maxBudget);
        List<ItineraryTemplate> matchingTemplates = templateRepository
                .findByStatusOrderByPublishedAtDesc(TemplateStatus.PUBLISHED)
                .stream()
                .filter(template -> matchesSearch(template, destination, minDays, maxDays,
                        minBudget, maxBudget, activity, tag))
                .toList();
        return toPage(matchingTemplates, pageable);
    }

    public ItineraryTemplateResponse getPublished(String templateId) {
        ItineraryTemplate template = findTemplate(templateId);
        if (template.getStatus() != TemplateStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lịch trình mẫu");
        }
        return toResponse(template);
    }

    public List<ItineraryTemplateResponse> recommend(
            String destination,
            Integer durationDays,
            BigDecimal budget,
            int size
    ) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "size phải từ 1 đến 50");
        }
        if (durationDays != null && (durationDays < 1 || durationDays > 60)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days phải từ 1 đến 60");
        }
        if (budget != null && budget.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "budget không được âm");
        }

        List<ItineraryTemplate> candidates = templateRepository
                .findByStatusOrderByPublishedAtDesc(TemplateStatus.PUBLISHED);
        return candidates.stream()
                .sorted(Comparator.comparingInt((ItineraryTemplate template) ->
                                recommendationScore(template, destination, durationDays, budget))
                        .reversed()
                        .thenComparing(ItineraryTemplate::getPublishedAt,
                                Comparator.nullsLast(Comparator.<Instant>reverseOrder())))
                .limit(size)
                .map(this::toResponse)
                .toList();
    }

    public Page<ItineraryTemplateResponse> listForAdmin(
            TemplateStatus status,
            int page,
            int size
    ) {
        Pageable pageable = pageRequest(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"));
        List<ItineraryTemplate> templates = status == null
                ? templateRepository.findAll(pageable.getSort())
                : templateRepository.findByStatusOrderByUpdatedAtDesc(status);
        return toPage(templates, pageable);
    }

    public ItineraryTemplateResponse getForAdmin(String templateId) {
        return toResponse(findTemplate(templateId));
    }

    public ItineraryTemplateResponse create(
            String adminUserId,
            @Valid SaveItineraryTemplateRequest request
    ) {
        ObjectId adminId = parseId(adminUserId);
        validateTemplate(request);

        Instant now = Instant.now();
        ItineraryTemplate template = new ItineraryTemplate();
        template.setId(new ObjectId());
        template.setCreatedBy(adminId);
        template.setCreatedAt(now);
        applyRequest(template, request);
        template.setStatus(TemplateStatus.DRAFT);
        template.setUpdatedBy(adminId);
        template.setUpdatedAt(now);
        return toResponse(templateRepository.insert(template));
    }

    public ItineraryTemplateResponse update(
            String templateId,
            String adminUserId,
            @Valid SaveItineraryTemplateRequest request
    ) {
        ObjectId adminId = parseId(adminUserId);
        validateTemplate(request);
        ItineraryTemplate template = findTemplate(templateId);
        applyRequest(template, request);
        template.setUpdatedBy(adminId);
        template.setUpdatedAt(Instant.now());
        // Editing a published template returns it to draft so users never copy an unreviewed revision.
        template.setStatus(TemplateStatus.DRAFT);
        template.setPublishedAt(null);
        return toResponse(templateRepository.save(template));
    }

    public ItineraryTemplateResponse publish(String templateId, String adminUserId) {
        ObjectId adminId = parseId(adminUserId);
        ItineraryTemplate template = findTemplate(templateId);
        validateStoredTemplate(template);
        template.setStatus(TemplateStatus.PUBLISHED);
        template.setPublishedAt(Instant.now());
        template.setUpdatedAt(template.getPublishedAt());
        template.setUpdatedBy(adminId);
        return toResponse(templateRepository.save(template));
    }

    public ItineraryTemplateResponse unpublish(String templateId, String adminUserId) {
        ObjectId adminId = parseId(adminUserId);
        ItineraryTemplate template = findTemplate(templateId);
        template.setStatus(TemplateStatus.DRAFT);
        template.setPublishedAt(null);
        template.setUpdatedAt(Instant.now());
        template.setUpdatedBy(adminId);
        return toResponse(templateRepository.save(template));
    }

    public void delete(String templateId) {
        templateRepository.delete(findTemplate(templateId));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public TripResponse copyToTrip(
            String templateId,
            String currentUserId,
            @Valid CreateTripFromTemplateRequest request
    ) {
        ItineraryTemplate template = findTemplate(templateId);
        if (template.getStatus() != TemplateStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lịch trình mẫu");
        }

        validateStoredTemplate(template);
        LocalDate startDate = request.startDate();
        LocalDate endDate = startDate.plusDays(template.getDurationDays() - 1L);
        BigDecimal budget = request.estimatedBudget() == null
                ? template.getEstimatedBudget()
                : request.estimatedBudget();

        CreateTripRequest createTripRequest = new CreateTripRequest();
        createTripRequest.setName(request.name().strip());
        createTripRequest.setDestination(template.getDestination());
        createTripRequest.setStartDate(startDate.atStartOfDay(ZONE).toInstant());
        createTripRequest.setEndDate(endDate.atStartOfDay(ZONE).toInstant());
        createTripRequest.setEstimatedBudget(budget);

        // TripService creates the Trip and organizer membership. Its transaction joins this transaction.
        TripResponse created = trips.createTrip(currentUserId, createTripRequest);
        Trip trip = tripRepository.findById(parseId(created.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Không tải lại được chuyến đi vừa tạo"));

        List<ItineraryDay> newTripDays = trip.getItineraryDays();
        for (TemplateDay templateDay : template.getDays()) {
            ItineraryDay targetDay = newTripDays.get(templateDay.getDayNumber() - 1);
            List<ItineraryItem> copiedItems = new ArrayList<>();
            List<TemplateActivity> activities = templateDay.getActivities().stream()
                    .sorted(Comparator.comparingInt(TemplateActivity::getOrder))
                    .toList();

            for (TemplateActivity activity : activities) {
                ItineraryItem item = new ItineraryItem();
                item.setId(new ObjectId());
                item.setTitle(activity.getTitle());
                item.setOrder(copiedItems.size() + 1);
                item.setStartTime(activity.getStartTime());
                item.setEndTime(activity.getEndTime());
                item.setNote(activity.getNote() == null ? "" : activity.getNote());
                item.setPlaceId(activity.getPlaceId());
                item.setVersion(1L);
                item.setUpdatedAt(Instant.now());
                copiedItems.add(item);
            }
            targetDay.setItems(copiedItems);
        }

        tripRepository.save(trip);
        return tripMapper.toResponse(trip, true);
    }

    private boolean matchesSearch(
            ItineraryTemplate template,
            String destination,
            Integer minDays,
            Integer maxDays,
            BigDecimal minBudget,
            BigDecimal maxBudget,
            String activity,
            String tag
    ) {
        if (destination != null && !destination.isBlank()
                && !containsIgnoreCase(template.getDestination(), destination)) {
            return false;
        }
        if (minDays != null && template.getDurationDays() < minDays) {
            return false;
        }
        if (maxDays != null && template.getDurationDays() > maxDays) {
            return false;
        }
        if (minBudget != null && template.getEstimatedBudget().compareTo(minBudget) < 0) {
            return false;
        }
        if (maxBudget != null && template.getEstimatedBudget().compareTo(maxBudget) > 0) {
            return false;
        }
        if (tag != null && !tag.isBlank() && !hasTag(template, tag)) {
            return false;
        }
        return activity == null || activity.isBlank() || hasActivity(template, activity);
    }

    private void validateSearchFilters(
            Integer minDays,
            Integer maxDays,
            BigDecimal minBudget,
            BigDecimal maxBudget
    ) {
        if ((minDays != null && (minDays < 1 || minDays > 60))
                || (maxDays != null && (maxDays < 1 || maxDays > 60))
                || (minDays != null && maxDays != null && minDays > maxDays)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khoảng số ngày lọc không hợp lệ");
        }
        if ((minBudget != null && minBudget.signum() < 0)
                || (maxBudget != null && maxBudget.signum() < 0)
                || (minBudget != null && maxBudget != null && minBudget.compareTo(maxBudget) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khoảng ngân sách lọc không hợp lệ");
        }
    }

    private boolean hasTag(ItineraryTemplate template, String requestedTag) {
        if (template.getTags() == null) {
            return false;
        }
        return template.getTags().stream().anyMatch(tag ->
                tag.equalsIgnoreCase(requestedTag.strip()));
    }

    private boolean hasActivity(ItineraryTemplate template, String requestedActivity) {
        if (template.getDays() == null) {
            return false;
        }
        return template.getDays().stream()
                .filter(day -> day.getActivities() != null)
                .flatMap(day -> day.getActivities().stream())
                .anyMatch(activity -> containsIgnoreCase(activity.getTitle(), requestedActivity));
    }

    private boolean containsIgnoreCase(String value, String requestedValue) {
        return value != null && value.toLowerCase(Locale.ROOT)
                .contains(requestedValue.strip().toLowerCase(Locale.ROOT));
    }

    private Page<ItineraryTemplateResponse> toPage(List<ItineraryTemplate> templates, Pageable pageable) {
        long start = pageable.getOffset();
        if (start >= templates.size()) {
            return new PageImpl<>(List.of(), pageable, templates.size());
        }
        int fromIndex = (int) start;
        int toIndex = Math.min(fromIndex + pageable.getPageSize(), templates.size());
        List<ItineraryTemplateResponse> content = templates.subList(fromIndex, toIndex)
                .stream().map(this::toResponse).toList();
        return new PageImpl<>(content, pageable, templates.size());
    }

    private int recommendationScore(
            ItineraryTemplate template,
            String destination,
            Integer durationDays,
            BigDecimal budget
    ) {
        int score = 0;
        if (destination != null && !destination.isBlank()) {
            String requested = destination.strip().toLowerCase(Locale.ROOT);
            String candidate = template.getDestination().toLowerCase(Locale.ROOT);
            if (candidate.equals(requested)) {
                score += 100;
            } else if (candidate.contains(requested) || requested.contains(candidate)) {
                score += 50;
            }
        }
        if (durationDays != null) {
            score += Math.max(0, 40 - 10 * Math.abs(template.getDurationDays() - durationDays));
        }
        if (budget != null) {
            if (template.getEstimatedBudget().compareTo(budget) <= 0) {
                score += 30;
            } else {
                score -= 10;
            }
        }
        return score;
    }

    private Pageable pageRequest(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page phải từ 0; size phải từ 1 đến 50");
        }
        return PageRequest.of(page, size, sort);
    }

    private void validateTemplate(SaveItineraryTemplateRequest request) {
        BigDecimal budget = request.estimatedBudget();
        if (budget == null || budget.signum() < 0 || budget.stripTrailingZeros().scale() > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ngân sách mẫu phải là số nguyên VND không âm");
        }
        if (request.days().size() != request.durationDays()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Số phần tử days phải bằng durationDays");
        }

        Set<Integer> dayNumbers = new HashSet<>();
        List<ItineraryDay> validationDays = itinerarySchedule.createDays(
                LocalDate.of(2026, 1, 1).atStartOfDay(ZONE).toInstant(),
                LocalDate.of(2026, 1, 1).plusDays(request.durationDays() - 1L)
                        .atStartOfDay(ZONE).toInstant());

        for (SaveItineraryTemplateRequest.TemplateDayRequest sourceDay : request.days()) {
            if (sourceDay.dayNumber() < 1 || sourceDay.dayNumber() > request.durationDays()
                    || !dayNumbers.add(sourceDay.dayNumber())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Mỗi ngày phải có dayNumber duy nhất từ 1 đến durationDays");
            }
            if (sourceDay.activities().size() > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Mỗi ngày không được có quá 100 hoạt động");
            }

            ItineraryDay validationDay = validationDays.get(sourceDay.dayNumber() - 1);
            List<ItineraryItem> validationItems = new ArrayList<>();
            Set<Integer> orders = new HashSet<>();
            for (SaveItineraryTemplateRequest.TemplateActivityRequest sourceActivity : sourceDay.activities()) {
                if (!orders.add(sourceActivity.order())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Thứ tự hoạt động trong cùng ngày không được trùng");
                }
                ItineraryItem activity = new ItineraryItem();
                activity.setId(new ObjectId());
                activity.setTitle(sourceActivity.title().strip());
                activity.setOrder(sourceActivity.order());
                activity.setStartTime(sourceActivity.startTime());
                activity.setEndTime(sourceActivity.endTime());
                activity.setNote(sourceActivity.note() == null ? "" : sourceActivity.note());
                if (sourceActivity.placeId() != null) {
                    ObjectId placeId = parseId(sourceActivity.placeId());
                    if (!places.existsById(placeId)) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Địa điểm trong hoạt động không tồn tại: " + sourceActivity.placeId());
                    }
                    activity.setPlaceId(placeId);
                }
                validationItems.add(activity);
            }
            for (int order = 1; order <= sourceDay.activities().size(); order++) {
                if (!orders.contains(order)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Thứ tự hoạt động trong mỗi ngày phải liên tục từ 1");
                }
            }
            validationDay.setItems(validationItems);
        }

        if (dayNumbers.size() != request.durationDays()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "days phải khai báo đủ từng ngày trong lịch trình");
        }

        Instant templateEnd = validationDays.get(validationDays.size() - 1).getDate();
        for (ItineraryDay day : validationDays) {
            for (ItineraryItem item : day.getItems()) {
                ItinerarySchedule.TimeRange timeRange = itinerarySchedule.resolveTimeRange(
                        day.getDate(), templateEnd, item.getStartTime(), item.getEndTime());
                itinerarySchedule.validateNoOverlap(validationDays, templateEnd, timeRange, item.getId());
            }
        }
    }

    private void validateStoredTemplate(ItineraryTemplate template) {
        if (template.getName() == null || template.getDestination() == null
                || template.getDurationDays() < 1 || template.getDays() == null
                || template.getDays().size() != template.getDurationDays()
                || template.getEstimatedBudget() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lịch trình mẫu chưa đủ dữ liệu để công bố hoặc sao chép");
        }
        // Reuse request validation so old/incomplete records cannot publish invalid hours or places.
        List<SaveItineraryTemplateRequest.TemplateDayRequest> days = new ArrayList<>();
        for (TemplateDay day : template.getDays()) {
            List<SaveItineraryTemplateRequest.TemplateActivityRequest> activities = new ArrayList<>();
            if (day.getActivities() != null) {
                for (TemplateActivity activity : day.getActivities()) {
                    activities.add(new SaveItineraryTemplateRequest.TemplateActivityRequest(
                            activity.getTitle(), activity.getOrder(), activity.getStartTime(),
                            activity.getEndTime(), activity.getNote(),
                            activity.getPlaceId() == null ? null : activity.getPlaceId().toHexString()));
                }
            }
            days.add(new SaveItineraryTemplateRequest.TemplateDayRequest(day.getDayNumber(), activities));
        }
        validateTemplate(new SaveItineraryTemplateRequest(template.getName(), template.getDescription(),
                template.getDestination(), template.getDurationDays(), template.getEstimatedBudget(),
                template.getTags(), days));
    }

    private void applyRequest(ItineraryTemplate template, SaveItineraryTemplateRequest request) {
        template.setName(request.name().strip());
        template.setDescription(request.description() == null ? "" : request.description().strip());
        template.setDestination(request.destination().strip());
        template.setDurationDays(request.durationDays());
        template.setEstimatedBudget(request.estimatedBudget());
        template.setTags(request.tags() == null ? List.of() : request.tags().stream()
                .map(String::strip).filter(value -> !value.isEmpty()).distinct().toList());

        List<TemplateDay> days = new ArrayList<>();
        request.days().stream().sorted(Comparator.comparingInt(SaveItineraryTemplateRequest.TemplateDayRequest::dayNumber))
                .forEach(sourceDay -> {
                    TemplateDay day = new TemplateDay();
                    day.setDayNumber(sourceDay.dayNumber());
                    List<TemplateActivity> activities = new ArrayList<>();
                    sourceDay.activities().stream()
                            .sorted(Comparator.comparingInt(SaveItineraryTemplateRequest.TemplateActivityRequest::order))
                            .forEach(sourceActivity -> {
                                TemplateActivity activity = new TemplateActivity();
                                activity.setTitle(sourceActivity.title().strip());
                                activity.setOrder(sourceActivity.order());
                                activity.setStartTime(sourceActivity.startTime());
                                activity.setEndTime(sourceActivity.endTime());
                                activity.setNote(sourceActivity.note() == null ? "" : sourceActivity.note().strip());
                                activity.setPlaceId(sourceActivity.placeId() == null
                                        ? null : new ObjectId(sourceActivity.placeId()));
                                activities.add(activity);
                            });
                    day.setActivities(activities);
                    days.add(day);
                });
        template.setDays(days);
    }

    private ItineraryTemplate findTemplate(String templateId) {
        ObjectId id = parseId(templateId);
        return templateRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy lịch trình mẫu"
                ));
    }

    private ObjectId parseId(String id) {
        if (id == null || !ObjectId.isValid(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID không hợp lệ");
        }
        return new ObjectId(id);
    }

    private ItineraryTemplateResponse toResponse(ItineraryTemplate template) {
        List<ItineraryTemplateResponse.TemplateDayResponse> days = template.getDays() == null
                ? List.of()
                : template.getDays().stream().map(day -> new ItineraryTemplateResponse.TemplateDayResponse(
                        day.getDayNumber(), day.getActivities() == null ? List.of()
                        : day.getActivities().stream().map(activity ->
                                new ItineraryTemplateResponse.TemplateActivityResponse(
                                        activity.getTitle(), activity.getOrder(), activity.getStartTime(),
                                        activity.getEndTime(), activity.getNote(),
                                        activity.getPlaceId() == null ? null : activity.getPlaceId().toHexString()))
                                .toList())).toList();
        return new ItineraryTemplateResponse(template.getId().toHexString(), template.getName(),
                template.getDescription(), template.getDestination(), template.getDurationDays(),
                template.getEstimatedBudget(), template.getTags() == null ? List.of() : template.getTags(),
                days, template.getStatus(), template.getCreatedAt(), template.getUpdatedAt(), template.getPublishedAt());
    }
}
