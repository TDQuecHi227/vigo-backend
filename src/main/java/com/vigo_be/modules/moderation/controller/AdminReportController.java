package com.vigo_be.modules.moderation.controller;

import com.vigo_be.modules.moderation.dto.ReportResponse;
import com.vigo_be.modules.moderation.dto.UpdateReportStatusRequest;
import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import com.vigo_be.modules.moderation.service.ReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/reports")
@RequiredArgsConstructor
public class AdminReportController {
    private final ReportService reports;

    @GetMapping
    public PagedModel<ReportResponse> list(
            @RequestParam(required = false) ReportStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ReportResponse> result = reports.listForAdmin(status, page, size);
        return new PagedModel<>(result);
    }

    @PatchMapping("/{reportId}/status")
    public ReportResponse updateStatus(
            @PathVariable String reportId,
            Authentication authentication,
            @Valid @RequestBody UpdateReportStatusRequest request) {
        return reports.updateStatus(reportId, authentication.getName(), request);
    }
}
