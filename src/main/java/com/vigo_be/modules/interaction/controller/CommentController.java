package com.vigo_be.modules.interaction.controller;

import java.net.URI;

import com.vigo_be.modules.interaction.dto.request.CreateCommentRequest;
import com.vigo_be.modules.interaction.dto.request.UpdateCommentRequest;
import com.vigo_be.modules.interaction.dto.response.CommentResponse;
import com.vigo_be.modules.interaction.service.CommentService;
import com.vigo_be.modules.interaction.service.InteractionValidation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService comments;

    @GetMapping("/items/{itemId}/comments")
    public PagedModel<CommentResponse> list(@PathVariable String tripId, @PathVariable String itemId,
                                           Authentication authentication,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        String actorUserId = InteractionAuthentication.currentUserId(authentication);
        Page<CommentResponse> result = comments.listComments(tripId, itemId, actorUserId, page, size);
        return new PagedModel<>(result);
    }

    @PostMapping("/items/{itemId}/comments")
    public ResponseEntity<CommentResponse> create(@PathVariable String tripId, @PathVariable String itemId,
                                                  Authentication authentication,
                                                  @Valid @RequestBody CreateCommentRequest request) {
        String actorUserId = InteractionAuthentication.currentUserId(authentication);
        CommentResponse response = comments.createComment(tripId, itemId, actorUserId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/trips/{tripId}/comments/{commentId}")
                .buildAndExpand(tripId, response.getId()).toUri();
        return ResponseEntity.created(location).body(response);
    }

    @PatchMapping("/comments/{commentId}")
    public CommentResponse update(@PathVariable String tripId, @PathVariable String commentId,
                                   Authentication authentication,
                                   @Valid @RequestBody UpdateCommentRequest request) {
        String actorUserId = InteractionAuthentication.currentUserId(authentication);
        return comments.updateComment(tripId, commentId, actorUserId, request);
    }

    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<Void> delete(@PathVariable String tripId, @PathVariable String commentId,
                                        Authentication authentication,
                                        @RequestParam(required = false) Long expectedVersion) {
        String actorUserId = InteractionAuthentication.currentUserId(authentication);
        InteractionValidation.requireExpectedVersion(expectedVersion);
        comments.deleteComment(tripId, commentId, actorUserId, expectedVersion);
        return ResponseEntity.noContent().build();
    }
}
