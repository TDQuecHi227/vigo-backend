package com.vigo_be.modules.moderation.controller;

import com.vigo_be.modules.moderation.dto.CreateReportRequest;
import com.vigo_be.modules.moderation.dto.ReportResponse;
import com.vigo_be.modules.moderation.service.ReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {
    private final ReportService reports;

    @PostMapping
    public ResponseEntity<ReportResponse> create(
            Authentication authentication,
            @Valid @RequestBody CreateReportRequest request) {
        ReportResponse response = reports.create(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
