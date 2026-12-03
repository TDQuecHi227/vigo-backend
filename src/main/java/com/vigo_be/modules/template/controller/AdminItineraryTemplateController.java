package com.vigo_be.modules.template.controller;

import com.vigo_be.modules.template.dto.request.SaveItineraryTemplateRequest;
import com.vigo_be.modules.template.dto.response.ItineraryTemplateResponse;
import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateStatus;
import com.vigo_be.modules.template.service.ItineraryTemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/admin/itinerary-templates")
@RequiredArgsConstructor
public class AdminItineraryTemplateController {

    private final ItineraryTemplateService templates;

    @GetMapping
    public PagedModel<ItineraryTemplateResponse> list(
            @RequestParam(required = false) TemplateStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return new PagedModel<>(templates.listForAdmin(status, page, size));
    }

    @GetMapping("/{templateId}")
    public ItineraryTemplateResponse get(@PathVariable String templateId) {
        return templates.getForAdmin(templateId);
    }

    @PostMapping
    public ResponseEntity<ItineraryTemplateResponse> create(
            Authentication authentication,
            @Valid @RequestBody SaveItineraryTemplateRequest request
    ) {
        ItineraryTemplateResponse response = templates.create(authentication.getName(), request);
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{templateId}").buildAndExpand(response.id()).toUri()).body(response);
    }

    @PutMapping("/{templateId}")
    public ItineraryTemplateResponse update(
            @PathVariable String templateId,
            Authentication authentication,
            @Valid @RequestBody SaveItineraryTemplateRequest request
    ) {
        return templates.update(templateId, authentication.getName(), request);
    }

    @PostMapping("/{templateId}/publish")
    public ItineraryTemplateResponse publish(@PathVariable String templateId, Authentication authentication) {
        return templates.publish(templateId, authentication.getName());
    }

    @PostMapping("/{templateId}/unpublish")
    public ItineraryTemplateResponse unpublish(@PathVariable String templateId, Authentication authentication) {
        return templates.unpublish(templateId, authentication.getName());
    }

    @DeleteMapping("/{templateId}")
    public ResponseEntity<Void> delete(@PathVariable String templateId) {
        templates.delete(templateId);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
