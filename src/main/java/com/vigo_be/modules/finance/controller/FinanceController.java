package com.vigo_be.modules.finance.controller;

import java.util.List;

import com.vigo_be.modules.finance.dto.request.CreateExpenseRequest;
import com.vigo_be.modules.finance.dto.request.CreateSettlementRequest;
import com.vigo_be.modules.finance.dto.request.UpdateExpenseRequest;
import com.vigo_be.modules.finance.dto.response.ExpenseResponse;
import com.vigo_be.modules.finance.dto.response.SettlementResponse;
import com.vigo_be.modules.finance.dto.response.TripBalancesResponse;
import com.vigo_be.modules.finance.service.ExpenseService;
import com.vigo_be.modules.finance.service.SettlementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
public class FinanceController {

    private final ExpenseService expenseService;
    private final SettlementService settlementService;

    @GetMapping("/expenses")
    public List<ExpenseResponse> listExpenses(@PathVariable String tripId, Authentication authentication) {
        return expenseService.listExpenses(tripId, currentUserId(authentication));
    }

    @PostMapping("/expenses")
    public ResponseEntity<ExpenseResponse> createExpense(@PathVariable String tripId, Authentication authentication,
            @Valid @RequestBody CreateExpenseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(expenseService.createExpense(tripId, currentUserId(authentication), request));
    }

    @PutMapping("/expenses/{expenseId}")
    public ExpenseResponse updateExpense(@PathVariable String tripId, @PathVariable String expenseId,
            Authentication authentication, @Valid @RequestBody UpdateExpenseRequest request) {
        return expenseService.updateExpense(tripId, expenseId, currentUserId(authentication), request);
    }

    @DeleteMapping("/expenses/{expenseId}")
    public ResponseEntity<Void> deleteExpense(@PathVariable String tripId, @PathVariable String expenseId,
            Authentication authentication) {
        expenseService.deleteExpense(tripId, expenseId, currentUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/balances")
    public TripBalancesResponse getBalances(@PathVariable String tripId, Authentication authentication) {
        return settlementService.getBalances(tripId, currentUserId(authentication));
    }

    @GetMapping("/settlements")
    public List<SettlementResponse> listSettlements(@PathVariable String tripId, Authentication authentication) {
        return settlementService.listSettlements(tripId, currentUserId(authentication));
    }

    @PostMapping("/settlements")
    public ResponseEntity<SettlementResponse> createSettlement(@PathVariable String tripId,
            Authentication authentication, @Valid @RequestBody CreateSettlementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(settlementService.createSettlement(tripId, currentUserId(authentication), request));
    }

    @PatchMapping("/settlements/{settlementId}/confirm")
    public SettlementResponse confirmSettlement(@PathVariable String tripId, @PathVariable String settlementId,
            Authentication authentication) {
        return settlementService.confirmSettlement(tripId, settlementId, currentUserId(authentication));
    }

    @PatchMapping("/settlements/{settlementId}/reject")
    public SettlementResponse rejectSettlement(@PathVariable String tripId, @PathVariable String settlementId,
            Authentication authentication) {
        return settlementService.rejectSettlement(tripId, settlementId, currentUserId(authentication));
    }

    @PatchMapping("/settlements/{settlementId}/cancel")
    public ResponseEntity<Void> cancelSettlement(@PathVariable String tripId, @PathVariable String settlementId,
            Authentication authentication) {
        settlementService.cancelSettlement(tripId, settlementId, currentUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    private String currentUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        String userId = authentication.getName();
        if (userId == null || !ObjectId.isValid(userId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated principal must contain a valid user ID");
        }
        return userId;
    }
}
