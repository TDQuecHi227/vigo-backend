package com.vigo_be.modules.interaction.controller;

import java.net.URI;
import com.vigo_be.modules.interaction.dto.request.ConfirmVoteRequest;
import com.vigo_be.modules.interaction.dto.request.CreateVoteRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.request.VoteVersionRequest;
import com.vigo_be.modules.interaction.dto.response.ConfirmVoteResponse;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.service.VoteLifecycleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
public class VoteLifecycleController {
    private final VoteLifecycleService votes;

    @PostMapping("/items/{itemId}/votes")
    public ResponseEntity<VoteResponse> create(@PathVariable String tripId, @PathVariable String itemId,
            Authentication authentication, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreateVoteRequest request) {
        VoteResponse result = votes.createReplacement(tripId, itemId,
                InteractionAuthentication.currentUserId(authentication), key, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/trips/{tripId}/votes/{voteId}").buildAndExpand(tripId, result.getId()).toUri();
        return ResponseEntity.created(location).body(result);
    }

    @PostMapping("/votes/{voteId}/close")
    public VoteResponse close(@PathVariable String tripId, @PathVariable String voteId,
            Authentication authentication, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody VoteVersionRequest request) {
        return votes.close(tripId, voteId, InteractionAuthentication.currentUserId(authentication), key, request);
    }

    @PostMapping("/votes/{voteId}/reopen")
    public VoteResponse reopen(@PathVariable String tripId, @PathVariable String voteId,
            Authentication authentication, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody VoteDeadlineRequest request) {
        return votes.reopen(tripId, voteId, InteractionAuthentication.currentUserId(authentication), key, request);
    }

    @PostMapping("/votes/{voteId}/confirm")
    public ConfirmVoteResponse confirm(@PathVariable String tripId, @PathVariable String voteId,
            Authentication authentication, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ConfirmVoteRequest request) {
        return votes.confirm(tripId, voteId, InteractionAuthentication.currentUserId(authentication), key, request);
    }

    @PostMapping("/votes/{voteId}/cancel")
    public VoteResponse cancel(@PathVariable String tripId, @PathVariable String voteId,
            Authentication authentication, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody VoteVersionRequest request) {
        return votes.cancel(tripId, voteId, InteractionAuthentication.currentUserId(authentication), key, request);
    }
}
