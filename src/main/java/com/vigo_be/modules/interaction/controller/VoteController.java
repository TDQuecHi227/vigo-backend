package com.vigo_be.modules.interaction.controller;

import java.net.URI;
import java.util.List;

import com.vigo_be.modules.interaction.dto.request.AddVoteOptionRequest;
import com.vigo_be.modules.interaction.dto.request.CastBallotRequest;
import com.vigo_be.modules.interaction.dto.request.VoteDeadlineRequest;
import com.vigo_be.modules.interaction.dto.response.AddVoteOptionResult;
import com.vigo_be.modules.interaction.dto.response.VoteResponse;
import com.vigo_be.modules.interaction.service.InteractionValidation;
import com.vigo_be.modules.interaction.service.VoteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
public class VoteController {

    private final VoteService votes;

    @GetMapping("/items/{itemId}/votes")
    public List<VoteResponse> list(@PathVariable String tripId, @PathVariable String itemId,
                                   Authentication authentication) {
        return votes.listVotes(tripId, itemId, InteractionAuthentication.currentUserId(authentication));
    }

    @GetMapping("/votes/{voteId}")
    public VoteResponse get(@PathVariable String tripId, @PathVariable String voteId,
                            Authentication authentication) {
        return votes.getVote(tripId, voteId, InteractionAuthentication.currentUserId(authentication));
    }

    @PostMapping("/items/{itemId}/vote-options")
    public ResponseEntity<VoteResponse> addOption(@PathVariable String tripId, @PathVariable String itemId,
                                                  Authentication authentication,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                  @Valid @RequestBody AddVoteOptionRequest request) {
        AddVoteOptionResult result = votes.addOption(tripId, itemId,
                InteractionAuthentication.currentUserId(authentication), key, request);
        if (result.isCreatedVote()) {
            URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/trips/{tripId}/votes/{voteId}")
                    .buildAndExpand(tripId, result.getVote().getId()).toUri();
            return ResponseEntity.created(location).body(result.getVote());
        }
        return ResponseEntity.ok(result.getVote());
    }

    @PutMapping("/votes/{voteId}/ballot")
    public VoteResponse cast(@PathVariable String tripId, @PathVariable String voteId,
                             Authentication authentication, @Valid @RequestBody CastBallotRequest request) {
        return votes.castBallot(tripId, voteId, InteractionAuthentication.currentUserId(authentication), request);
    }

    @DeleteMapping("/votes/{voteId}/ballot")
    public ResponseEntity<Void> withdraw(@PathVariable String tripId, @PathVariable String voteId,
                                         Authentication authentication,
                                         @RequestParam(required = false) Long expectedVersion) {
        String actorId = InteractionAuthentication.currentUserId(authentication);
        InteractionValidation.requireExpectedVersion(expectedVersion);
        votes.withdrawBallot(tripId, voteId, actorId, expectedVersion);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/votes/{voteId}/deadline")
    public VoteResponse deadline(@PathVariable String tripId, @PathVariable String voteId,
                                 Authentication authentication, @Valid @RequestBody VoteDeadlineRequest request) {
        return votes.updateDeadline(tripId, voteId, InteractionAuthentication.currentUserId(authentication), request);
    }
}
