package com.vigo_be.modules.interaction.exception;

import com.vigo_be.common.dto.ApiResponse;
import com.vigo_be.modules.interaction.controller.VoteController;
import com.vigo_be.modules.interaction.controller.VoteLifecycleController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Chỉ áp dụng Vote. Transaction đã rollback trước khi lỗi đi tới controller advice.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {VoteController.class, VoteLifecycleController.class})
public class VotePersistenceExceptionHandler {

    @ExceptionHandler({DuplicateKeyException.class, TransientDataAccessException.class})
    public ResponseEntity<ApiResponse<Void>> retryableWriteFailure(Exception exception) {
        InteractionException failure = InteractionException.collaborationBusy();
        return ResponseEntity.status(failure.getStatus())
                .body(ApiResponse.error(failure.getCode(), failure.getMessage()));
    }
}
