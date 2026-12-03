package com.vigo_be.modules.moderation.service;

import com.vigo_be.modules.audit.service.ActivityLogService;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.moderation.dto.CreateReportRequest;
import com.vigo_be.modules.moderation.dto.ReportResponse;
import com.vigo_be.modules.moderation.dto.UpdateReportStatusRequest;
import com.vigo_be.modules.moderation.model.Report;
import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import com.vigo_be.modules.moderation.repository.ReportRepository;
import com.vigo_be.modules.notification.model.Notification.NotificationType;
import com.vigo_be.modules.notification.service.NotificationService;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ReportService {
    private final ReportRepository reports;
    private final UserRepository users;
    private final TripRepository trips;
    private final CommentRepository comments;
    private final MongoTemplate mongo;
    private final ActivityLogService activityLogs;
    private final NotificationService notifications;

    public ReportResponse create(String reporterId, CreateReportRequest request) {
        ObjectId actorId = parseId(reporterId, "reporterId");
        ObjectId targetId = parseId(request.targetId(), "targetId");
        requireTargetExists(request.targetType(), targetId, actorId);
        if (reports.findByReporterIdAndTargetTypeAndTargetId(actorId, request.targetType(), targetId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bạn đã gửi báo cáo cho nội dung này rồi.");
        }

        Report report = new Report();
        report.setId(new ObjectId());
        report.setReporterId(actorId);
        report.setType(request.type());
        report.setTargetType(request.targetType());
        report.setTargetId(targetId);
        report.setDescription(request.description().strip());
        report.setStatus(ReportStatus.PENDING);
        report.setReportCount(1);
        report.setCreatedAt(Instant.now());
        try {
            report = reports.insert(report);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bạn đã gửi báo cáo cho nội dung này rồi.");
        }
        activityLogs.record(actorId, null, "REPORT_SUBMITTED", "REPORT", report.getId(),
                "Thành viên đã gửi báo cáo vi phạm.");
        return toResponse(report);
    }

    public Page<ReportResponse> listForAdmin(ReportStatus status, int page, int size) {
        Pageable pageable = pageRequest(page, size);
        Page<Report> result = status == null
                ? reports.findAllByOrderByCreatedAtAsc(pageable)
                : reports.findByStatusOrderByCreatedAtAsc(status, pageable);
        return new PageImpl<>(result.getContent().stream().map(this::toResponse).toList(),
                pageable, result.getTotalElements());
    }

    public ReportResponse updateStatus(String reportId, String adminId, UpdateReportStatusRequest request) {
        ObjectId parsedReportId = parseId(reportId, "reportId");
        ObjectId actorId = parseId(adminId, "adminId");
        Report report = reports.findById(parsedReportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy báo cáo."));
        requireValidTransition(report.getStatus(), request.status());

        Instant now = Instant.now();
        report.setStatus(request.status());
        report.setHandledById(actorId);
        String note = request.resolutionNote() == null ? "" : request.resolutionNote().strip();
        report.setResolutionNote(note);
        if (request.status() == ReportStatus.RESOLVED || request.status() == ReportStatus.DISMISSED) {
            report.setResolvedAt(now);
        } else {
            report.setResolvedAt(null);
        }

        Report saved = reports.save(report);
        activityLogs.record(actorId, null, "REPORT_STATUS_CHANGED", "REPORT", saved.getId(),
                "Admin đã cập nhật trạng thái báo cáo thành " + saved.getStatus() + ".");
        notifications.createForUser(saved.getReporterId(), null,
                "report-" + saved.getId().toHexString() + "-" + now.toEpochMilli(),
                NotificationType.REPORT_UPDATED,
                "Báo cáo của bạn đã được cập nhật trạng thái: " + saved.getStatus() + ".",
                "REPORT", saved.getId());
        return toResponse(saved);
    }

    private void requireTargetExists(Report.ReportTargetType type, ObjectId targetId, ObjectId reporterId) {
        boolean exists = switch (type) {
            case USER -> !targetId.equals(reporterId) && users.existsById(targetId);
            case TRIP -> trips.existsById(targetId);
            case COMMENT -> comments.existsById(targetId);
            case EXPENSE -> mongo.exists(Query.query(Criteria.where("_id").is(targetId)), "expenses");
        };
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Không tìm thấy nội dung được báo cáo.");
        }
    }

    private void requireValidTransition(ReportStatus current, ReportStatus next) {
        if (next == null || current == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái báo cáo không hợp lệ.");
        }
        if ((current == ReportStatus.RESOLVED || current == ReportStatus.DISMISSED) && current != next) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Báo cáo đã đóng, không thể đổi trạng thái trực tiếp.");
        }
    }

    private PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải từ 0; size phải từ 1 đến 50.");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt", "_id"));
    }

    private ReportResponse toResponse(Report report) {
        return new ReportResponse(
                report.getId().toHexString(),
                report.getReporterId().toHexString(),
                report.getHandledById() == null ? null : report.getHandledById().toHexString(),
                report.getType(),
                report.getTargetType(),
                report.getTargetId().toHexString(),
                report.getDescription(),
                report.getStatus(),
                report.getResolutionNote(),
                report.getCreatedAt(),
                report.getResolvedAt());
    }

    private ObjectId parseId(String value, String fieldName) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " không hợp lệ.");
        }
        return new ObjectId(value);
    }
}
