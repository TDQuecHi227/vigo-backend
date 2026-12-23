package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;

import com.vigo_be.modules.finance.dto.request.CreateSettlementRequest;
import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.finance.repository.SettlementRepository;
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
class SettlementServiceTest {

    private static final String TRIP = "64b000000000000000000041";
    private static final String USER = "64b000000000000000000042";
    private static final ObjectId TRIP_ID = new ObjectId(TRIP);
    private static final ObjectId USER_ID = new ObjectId(USER);

    @Mock private ExpenseRepository expenses;
    @Mock private SettlementRepository settlements;
    @Mock private FinanceAccessHelper access;
    @Mock private FinanceSplitCalculator calculator;
    @InjectMocks private SettlementService service;

    @Test
    void refusesSettlementFromMemberToThemself() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        CreateSettlementRequest request = new CreateSettlementRequest();
        request.setToMemberId(USER);
        request.setAmount(BigDecimal.valueOf(100));
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(access.parseObjectId(USER, "toMemberId")).thenReturn(USER_ID);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createSettlement(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(access, never()).loadTripMembersMap(TRIP_ID);
        verify(settlements, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsNonpositiveSettlementAmount() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        String recipient = "64b000000000000000000043";
        CreateSettlementRequest request = new CreateSettlementRequest();
        request.setToMemberId(recipient);
        request.setAmount(BigDecimal.ZERO);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(access.parseObjectId(recipient, "toMemberId")).thenReturn(new ObjectId(recipient));

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service.createSettlement(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(settlements, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refusesFractionalSettlementAmountBeforeSaving() {
        TripMember member = new TripMember();
        member.setRole(TripMember.TripRole.MEMBER);
        String recipient = "64b000000000000000000043";
        CreateSettlementRequest request = new CreateSettlementRequest();
        request.setToMemberId(recipient);
        request.setAmount(new BigDecimal("100.5"));
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(member);
        when(access.parseObjectId(recipient, "toMemberId")).thenReturn(new ObjectId(recipient));

        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> service.createSettlement(TRIP, USER, request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(settlements, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
