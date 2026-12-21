package com.vigo_be.modules.finance.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.model.Settlement.SettlementStatus;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.finance.repository.SettlementRepository;
import com.vigo_be.modules.finance.service.FinanceSplitCalculator.Ledger;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class FinanceLedgerService {
    private final ExpenseRepository expenses;
    private final SettlementRepository settlements;
    private final FinanceSplitCalculator calculator;

    // Call these checks while holding the trip write guard in the same transaction as the write.
    public void requireMemberCanLeave(ObjectId tripId, ObjectId userId) {
        List<Settlement> tripSettlements = settlements.findByTripIdOrderByCreateAtDesc(tripId);
        boolean hasPending = tripSettlements.stream().anyMatch(settlement ->
                settlement.getStatus() == SettlementStatus.PENDING_CONFIRMATION
                        && (userId.equals(settlement.getFromMemberId()) || userId.equals(settlement.getToMemberId())));
        if (hasPending) {
            throw new FinanceRuleException(HttpStatus.CONFLICT, "MEMBER_HAS_PENDING_SETTLEMENTS",
                    "Hãy xử lý các yêu cầu quyết toán đang chờ của thành viên trước khi rời chuyến.");
        }
        Ledger ledger = calculator.summarize(List.of(), expenses.findByTripIdOrderByCreatedAtDesc(tripId),
                tripSettlements);
        if (ledger.netBalance(userId).signum() != 0) {
            throw new FinanceRuleException(HttpStatus.CONFLICT, "MEMBER_HAS_OUTSTANDING_BALANCE",
                    "Hãy tất toán công nợ của thành viên trước khi rời chuyến.");
        }
    }

    void validateExpenseChange(ObjectId tripId, ObjectId expenseId, Expense replacement,
            Set<ObjectId> currentMembers) {
        List<Expense> existing = expenses.findByTripIdOrderByCreatedAtDesc(tripId);
        List<Expense> changed = new ArrayList<>(existing);
        if (expenseId != null) {
            changed.removeIf(expense -> expenseId.equals(expense.getId()));
        }
        if (replacement != null) {
            changed.add(replacement);
        }
        List<Settlement> tripSettlements = settlements.findByTripIdOrderByCreateAtDesc(tripId);
        Ledger after = calculator.summarize(List.of(), changed, tripSettlements);
        if (expenseId == null) {
            after.validateApiAmounts();
            return;
        }
        Ledger before = calculator.summarize(List.of(), existing, tripSettlements);
        for (ObjectId formerMember : after.accounts().keySet()) {
            if (currentMembers.contains(formerMember)) {
                continue;
            }
            var updatedBalance = after.netBalance(formerMember);
            if (updatedBalance.signum() != 0 && before.netBalance(formerMember).compareTo(updatedBalance) != 0) {
                throw new FinanceRuleException(HttpStatus.CONFLICT, "FORMER_MEMBER_BALANCE_CHANGED",
                        "Thay đổi khoản chi sẽ làm phát sinh hoặc thay đổi công nợ của người đã rời chuyến.");
            }
        }
        if (replacement != null || hasValidAmounts(before)) {
            after.validateApiAmounts();
        }
    }

    void validateConfirmedSettlement(ObjectId tripId, Settlement candidate) {
        List<Settlement> withConfirmation = new ArrayList<>(settlements.findByTripIdOrderByCreateAtDesc(tripId));
        if (candidate.getId() != null) {
            withConfirmation.removeIf(settlement -> candidate.getId().equals(settlement.getId()));
        }
        Settlement confirmed = new Settlement();
        confirmed.setFromMemberId(candidate.getFromMemberId());
        confirmed.setToMemberId(candidate.getToMemberId());
        confirmed.setAmount(candidate.getAmount());
        confirmed.setStatus(SettlementStatus.CONFIRMED);
        withConfirmation.add(confirmed);
        calculator.summarize(List.of(), expenses.findByTripIdOrderByCreatedAtDesc(tripId), withConfirmation)
                .validateApiAmounts();
    }

    private boolean hasValidAmounts(Ledger ledger) {
        try {
            ledger.validateApiAmounts();
            return true;
        } catch (FinanceRuleException exception) {
            // Allow deleting a historical expense as a way to repair an out-of-range ledger.
            return false;
        }
    }
}
