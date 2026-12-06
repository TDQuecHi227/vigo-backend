package com.vigo_be.modules.audit.controller;

import com.vigo_be.modules.audit.dto.ActivityLogResponse;
import com.vigo_be.modules.audit.service.ActivityLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trips/{tripId}/activity-logs")
@RequiredArgsConstructor
public class ActivityLogController {
    private final ActivityLogService activityLogs;

    @GetMapping
    public PagedModel<ActivityLogResponse> list(
            @PathVariable String tripId,
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ActivityLogResponse> result = activityLogs.listForTrip(
                tripId, authentication.getName(), page, size);
        return new PagedModel<>(result);
    }
}
