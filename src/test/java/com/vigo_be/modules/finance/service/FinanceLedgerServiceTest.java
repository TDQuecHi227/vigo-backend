package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.finance.repository.SettlementRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceLedgerServiceTest {

    private static final ObjectId TRIP_ID = new ObjectId("64b0000000000000000000e1");
    private static final ObjectId MEMBER_ID = new ObjectId("64b0000000000000000000e2");

    @Mock private ExpenseRepository expenses;
    @Mock private SettlementRepository settlements;

    @Test
    void blocksMemberLeavingWhileTheirSettlementIsPending() {
        Settlement pending = new Settlement();
        pending.setFromMemberId(MEMBER_ID);
        pending.setToMemberId(new ObjectId("64b0000000000000000000e3"));
        pending.setStatus(Settlement.SettlementStatus.PENDING_CONFIRMATION);
        when(settlements.findByTripIdOrderByCreateAtDesc(TRIP_ID)).thenReturn(List.of(pending));

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service().requireMemberCanLeave(TRIP_ID, MEMBER_ID));

        org.junit.jupiter.api.Assertions.assertEquals("MEMBER_HAS_PENDING_SETTLEMENTS", exception.getCode());
    }

    @Test
    void allowsMemberLeavingWhenLedgerHasNoOutstandingBalance() {
        when(settlements.findByTripIdOrderByCreateAtDesc(TRIP_ID)).thenReturn(List.of());
        when(expenses.findByTripIdOrderByCreatedAtDesc(TRIP_ID)).thenReturn(List.of());

        service().requireMemberCanLeave(TRIP_ID, MEMBER_ID);
    }

    @Test
    void validatesAWholeVndExpenseAgainstTheResultingLedger() {
        Expense replacement = new Expense();
        replacement.setTripId(TRIP_ID);
        replacement.setPayerId(MEMBER_ID);
        replacement.setAmount(BigDecimal.valueOf(500));
        when(expenses.findByTripIdOrderByCreatedAtDesc(TRIP_ID)).thenReturn(List.of());
        when(settlements.findByTripIdOrderByCreateAtDesc(TRIP_ID)).thenReturn(List.of());

        service().validateExpenseChange(TRIP_ID, null, replacement, Set.of(MEMBER_ID));
    }

    private FinanceLedgerService service() {
        return new FinanceLedgerService(expenses, settlements, new FinanceSplitCalculator());
    }
}
