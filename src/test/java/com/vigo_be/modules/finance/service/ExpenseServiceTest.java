package com.vigo_be.modules.finance.service;

import com.vigo_be.modules.finance.dto.request.CreateExpenseRequest;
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

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final String TRIP = "64b000000000000000000031";
    private static final String USER = "64b000000000000000000032";
    private static final ObjectId TRIP_ID = new ObjectId(TRIP);
    private static final ObjectId USER_ID = new ObjectId(USER);

    @Mock private ExpenseRepository expenses;
    @Mock private FinanceAccessHelper access;
    @Mock private FinanceSplitCalculator calculator;
    @InjectMocks private ExpenseService service;

    @Test
    void refusesZeroAmountBeforeLoadingMembersOrSavingExpense() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateExpenseRequest request = new CreateExpenseRequest();
        request.setDescription("Lunch");
        request.setAmount(0L);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createExpense(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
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
}
