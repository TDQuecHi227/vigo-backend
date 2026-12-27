package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.embedded.ExpenseShare;

import com.vigo_be.modules.finance.dto.request.CreateExpenseRequest;
import com.vigo_be.modules.finance.dto.request.UpdateExpenseRequest;
import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.model.FinanceMoney;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.trip.model.TripMember;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyCollection;
import static org.mockito.Mockito.eq;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final String TRIP = "64b000000000000000000031";
    private static final String USER = "64b000000000000000000032";
    private static final ObjectId TRIP_ID = new ObjectId(TRIP);
    private static final ObjectId USER_ID = new ObjectId(USER);

    @Mock private ExpenseRepository expenses;
    @Mock private FinanceAccessHelper access;
    @Mock private FinanceSplitCalculator calculator;
    @Mock private FinanceLedgerService ledger;
    @InjectMocks private ExpenseService service;

    @Test
    void refusesZeroAmountBeforeLoadingMembersOrSavingExpense() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateExpenseRequest request = new CreateExpenseRequest();
        request.setDescription("Lunch");
        request.setAmount(BigDecimal.ZERO);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service.createExpense(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(access, never()).loadTripMembersMap(TRIP_ID);
        verify(expenses, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refusesFractionalExpenseAmountBeforeLoadingMembersOrSavingExpense() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateExpenseRequest request = new CreateExpenseRequest();
        request.setDescription("Lunch");
        request.setAmount(new BigDecimal("1000.5"));
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service.createExpense(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(access, never()).loadTripMembersMap(TRIP_ID);
        verify(expenses, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refusesExpenseOverTheBusinessLimit() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateExpenseRequest request = new CreateExpenseRequest();
        request.setDescription("Large expense");
        request.setAmount(BigDecimal.valueOf(FinanceMoney.MAX_EXPENSE_AMOUNT + 1));
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service.createExpense(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("INVALID_EXPENSE_AMOUNT", exception.getCode());
        verify(access, never()).loadTripMembersMap(TRIP_ID);
        verify(expenses, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsInvalidTripIdBeforeAnyPersistenceCall() {
        when(access.parseObjectId("bad", "tripId")).thenThrow(
                new ResponseStatusException(HttpStatus.BAD_REQUEST));
        CreateExpenseRequest request = new CreateExpenseRequest();

        assertThrows(ResponseStatusException.class, () -> service.createExpense("bad", USER, request));

        verify(expenses, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void createsValidExpenseWithWholeVndAmountAndCalculatedShares() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateExpenseRequest request = new CreateExpenseRequest();
        request.setDescription("  Dinner  ");
        request.setAmount(new BigDecimal("5000"));
        request.setSplitMethod(Expense.SplitMethod.EQUAL);
        request.setParticipantIds(List.of(USER));
        ExpenseShare share = new ExpenseShare();
        share.setMemberId(USER_ID);
        share.setAmount(new BigDecimal("5000"));
        share.setRatio(1.0);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.parseObjectId(USER, "participantId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(Map.of(USER_ID, member));
        when(calculator.calculateShares(5000L, Expense.SplitMethod.EQUAL, List.of(USER_ID)))
                .thenReturn(List.of(share));
        when(expenses.save(any(Expense.class))).thenAnswer(invocation -> {
            Expense saved = invocation.getArgument(0);
            saved.setId(new ObjectId("64b000000000000000000033"));
            return saved;
        });
        when(access.loadUsersMap(anyCollection())).thenReturn(Map.of());

        var response = service.createExpense(TRIP, USER, request);

        assertEquals("Dinner", response.getDescription());
        assertEquals(5000L, response.getAmount());
        assertEquals(Expense.ExpenseCategory.OTHER, response.getCategory());
        assertEquals(1, response.getShares().size());
        var savedCaptor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        verify(expenses).save(savedCaptor.capture());
        assertEquals(USER_ID, savedCaptor.getValue().getPayerId());
        verify(ledger).validateExpenseChange(eq(TRIP_ID), eq(null), any(Expense.class), eq(java.util.Set.of(USER_ID)));
    }

    @Test
    void listsExpensesAfterReadMembershipCheck() {
        ObjectId expenseId = new ObjectId("64b000000000000000000037");
        Expense expense = expense(expenseId);
        expense.setAmount(BigDecimal.valueOf(5000));
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(expenses.findByTripIdOrderByCreatedAtDesc(TRIP_ID)).thenReturn(List.of(expense));
        when(access.loadUsersMap(anyCollection())).thenReturn(Map.of());

        var response = service.listExpenses(TRIP, USER);

        assertEquals(1, response.size());
        assertEquals(5000L, response.getFirst().getAmount());
        verify(access).requireTripMember(TRIP_ID, USER_ID);
    }

    @Test
    void updatesExpenseWhenCallerCreatedItAndRecalculatesShares() {
        ObjectId expenseId = new ObjectId("64b000000000000000000034");
        TripMember member = member();
        Expense existing = expense(expenseId);
        UpdateExpenseRequest request = new UpdateExpenseRequest();
        request.setDescription(" Updated dinner ");
        request.setAmount(BigDecimal.valueOf(7000));
        request.setSplitMethod(Expense.SplitMethod.EQUAL);
        request.setParticipantIds(List.of(USER));
        ExpenseShare share = new ExpenseShare();
        share.setMemberId(USER_ID);
        share.setAmount(BigDecimal.valueOf(7000));
        share.setRatio(1.0);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(expenseId.toHexString(), "expenseId")).thenReturn(expenseId);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.parseObjectId(USER, "participantId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(expenses.findByIdAndTripId(expenseId, TRIP_ID)).thenReturn(java.util.Optional.of(existing));
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(Map.of(USER_ID, member));
        when(calculator.calculateShares(7000L, Expense.SplitMethod.EQUAL, List.of(USER_ID)))
                .thenReturn(List.of(share));
        when(expenses.save(existing)).thenReturn(existing);
        when(access.loadUsersMap(anyCollection())).thenReturn(Map.of());

        var response = service.updateExpense(TRIP, expenseId.toHexString(), USER, request);

        assertEquals("Updated dinner", response.getDescription());
        assertEquals(7000L, response.getAmount());
        verify(ledger).validateExpenseChange(eq(TRIP_ID), eq(expenseId), eq(existing), eq(java.util.Set.of(USER_ID)));
        verify(access).publishFinanceEvent(TRIP_ID, expenseId, USER_ID,
                com.vigo_be.infrastructure.sse.TripEvent.Action.EXPENSE_UPDATED);
    }

    @Test
    void deletesEditableExpenseAfterLedgerValidation() {
        ObjectId expenseId = new ObjectId("64b000000000000000000035");
        TripMember member = member();
        Expense existing = expense(expenseId);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(expenseId.toHexString(), "expenseId")).thenReturn(expenseId);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(expenses.findByIdAndTripId(expenseId, TRIP_ID)).thenReturn(java.util.Optional.of(existing));
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(Map.of(USER_ID, member));

        service.deleteExpense(TRIP, expenseId.toHexString(), USER);

        verify(ledger).validateExpenseChange(eq(TRIP_ID), eq(expenseId), eq(null), eq(java.util.Set.of(USER_ID)));
        verify(expenses).delete(existing);
        verify(access).publishFinanceEvent(TRIP_ID, expenseId, USER_ID,
                com.vigo_be.infrastructure.sse.TripEvent.Action.EXPENSE_DELETED);
    }

    private TripMember member() {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b000000000000000000036"));
        member.setTripId(TRIP_ID);
        member.setUserId(USER_ID);
        member.setRole(TripMember.TripRole.MEMBER);
        return member;
    }

    private Expense expense(ObjectId id) {
        Expense expense = new Expense();
        expense.setId(id);
        expense.setTripId(TRIP_ID);
        expense.setCreatedBy(USER_ID);
        expense.setPayerId(USER_ID);
        expense.setDescription("Dinner");
        expense.setAmount(BigDecimal.valueOf(5000));
        expense.setSplitMethod(Expense.SplitMethod.EQUAL);
        expense.setShares(List.of());
        return expense;
    }
}
