package com.vigo_be.modules.moderation.service;

import com.vigo_be.modules.audit.service.ActivityLogService;
import com.vigo_be.modules.interaction.repository.CommentRepository;
import com.vigo_be.modules.moderation.dto.CreateReportRequest;
import com.vigo_be.modules.moderation.dto.UpdateReportStatusRequest;
import com.vigo_be.modules.moderation.model.Report;
import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import com.vigo_be.modules.moderation.model.Report.ReportTargetType;
import com.vigo_be.modules.moderation.model.Report.ReportType;
import com.vigo_be.modules.moderation.repository.ReportRepository;
import com.vigo_be.modules.notification.model.Notification.NotificationType;
import com.vigo_be.modules.notification.service.NotificationService;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.user.repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {
    private static final ObjectId REPORTER_ID = new ObjectId("64b000000000000000000001");
    private static final ObjectId TARGET_ID = new ObjectId("64b000000000000000000002");

    @Mock
    private ReportRepository reports;

    @Mock
    private UserRepository users;

    @Mock
    private TripRepository trips;

    @Mock
    private CommentRepository comments;

    @Mock
    private MongoTemplate mongo;

    @Mock
    private ActivityLogService activityLogs;

    @Mock
    private NotificationService notifications;

    @InjectMocks
    private ReportService reportService;

    @Test
    void createStoresPendingReportAndWritesActivityLog() {
        CreateReportRequest request = new CreateReportRequest(
                ReportType.USER_REPORT, ReportTargetType.USER, TARGET_ID.toHexString(), "  Spam content  ");
        when(users.existsById(TARGET_ID)).thenReturn(true);
        when(reports.findByReporterIdAndTargetTypeAndTargetId(REPORTER_ID, ReportTargetType.USER, TARGET_ID))
                .thenReturn(Optional.empty());
        when(reports.insert(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = reportService.create(REPORTER_ID.toHexString(), request);

        assertEquals(ReportStatus.PENDING, response.status());
        assertEquals("Spam content", response.description());
        verify(reports).insert(any(Report.class));
        verify(activityLogs).record(eq(REPORTER_ID), eq(null), eq("REPORT_SUBMITTED"), eq("REPORT"),
                any(ObjectId.class), eq("Thành viên đã gửi báo cáo vi phạm."));
    }

    @Test
    void createRejectsDuplicateReportFromSameReporterForSameTarget() {
        CreateReportRequest request = new CreateReportRequest(
                ReportType.USER_REPORT, ReportTargetType.USER, TARGET_ID.toHexString(), "Spam content");
        Report existing = new Report();
        when(users.existsById(TARGET_ID)).thenReturn(true);
        when(reports.findByReporterIdAndTargetTypeAndTargetId(REPORTER_ID, ReportTargetType.USER, TARGET_ID))
                .thenReturn(Optional.of(existing));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> reportService.create(REPORTER_ID.toHexString(), request));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(reports, never()).insert(any(Report.class));
    }

    @Test
    void adminStatusUpdateNotifiesReporter() {
        ObjectId reportId = new ObjectId("64b000000000000000000003");
        ObjectId adminId = new ObjectId("64b000000000000000000004");
        Report report = new Report();
        report.setId(reportId);
        report.setReporterId(REPORTER_ID);
        report.setStatus(ReportStatus.PENDING);
        report.setTargetId(TARGET_ID);
        report.setTargetType(ReportTargetType.USER);
        report.setType(ReportType.USER_REPORT);
        report.setDescription("Spam content");
        report.setCreatedAt(Instant.now());
        when(reports.findById(reportId)).thenReturn(Optional.of(report));
        when(reports.save(report)).thenReturn(report);

        var response = reportService.updateStatus(reportId.toHexString(), adminId.toHexString(),
                new UpdateReportStatusRequest(ReportStatus.RESOLVED, "Reviewed"));

        assertEquals(ReportStatus.RESOLVED, response.status());
        assertEquals("Reviewed", response.resolutionNote());
        verify(notifications).createForUser(eq(REPORTER_ID), eq(null), any(String.class),
                eq(NotificationType.REPORT_UPDATED), any(String.class), eq("REPORT"), eq(reportId));
    }
}
