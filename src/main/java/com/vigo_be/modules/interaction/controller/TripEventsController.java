package com.vigo_be.modules.interaction.controller;

import com.vigo_be.infrastructure.sse.SseDispatchAuthorization;
import com.vigo_be.infrastructure.sse.TripStreamException;
import com.vigo_be.infrastructure.sse.TripStreamService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/trips/{tripId}/events")
@RequiredArgsConstructor
public class TripEventsController {

    private final TripStreamService streams;

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(@PathVariable String tripId,
                                                 @RequestHeader(value = "Authorization", required = false) String authorization,
                                                 HttpServletRequest request) {
        if (!ObjectId.isValid(tripId)) {
            throw new TripStreamException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "tripId không hợp lệ.");
        }
        SseEmitter emitter = streams.subscribe(new ObjectId(tripId), authorization);
        // Chỉ đánh dấu sau khi subscribe đã xác thực JWT và membership thành công.
        SseDispatchAuthorization.markAuthorized(request);
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .header("X-Accel-Buffering", "no").body(emitter);
    }
}
