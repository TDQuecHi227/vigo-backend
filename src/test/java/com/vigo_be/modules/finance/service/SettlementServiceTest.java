package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;

import com.vigo_be.modules.finance.dto.request.CreateSettlementRequest;
import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.finance.repository.SettlementRepository;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.model.Settlement.SettlementStatus;
import com.vigo_be.modules.trip.model.TripMember;
import org.springframework.data.mongodb.core.MongoTemplate;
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
import static org.mockito.Mockito.anySet;
import static org.mockito.Mockito.eq;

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
    @Mock private MongoTemplate mongoTemplate;
    @Mock private FinanceLedgerService ledger;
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
    void listsSettlementAndFlagsTransactionFromFormerTripMember() {
        ObjectId senderId = new ObjectId("64b00000000000000000004b");
        Settlement pending = settlement("64b00000000000000000004c", senderId, USER_ID);
        TripMember recipient = member(TripMember.TripRole.MEMBER);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(settlements.findByTripIdOrderByCreateAtDesc(TRIP_ID)).thenReturn(java.util.List.of(pending));
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(java.util.Map.of(USER_ID, recipient));
        when(access.loadUsersMap(anySet())).thenReturn(java.util.Map.of());

        var response = service.listSettlements(TRIP, USER);

        assertEquals(1, response.size());
        assertEquals(true, response.getFirst().isRequiresManualResolution());
        assertEquals(SettlementStatus.PENDING_CONFIRMATION, response.getFirst().getStatus());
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

    @Test
    void createsPendingSettlementBetweenTwoTripMembers() {
        String recipient = "64b000000000000000000043";
        ObjectId recipientId = new ObjectId(recipient);
        TripMember caller = member(TripMember.TripRole.MEMBER);
        TripMember recipientMember = new TripMember();
        recipientMember.setRole(TripMember.TripRole.MEMBER);
        CreateSettlementRequest request = new CreateSettlementRequest();
        request.setToMemberId(recipient);
        request.setAmount(BigDecimal.valueOf(900));
        request.setNote("  paid back  ");
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.parseObjectId(recipient, "toMemberId")).thenReturn(recipientId);
        when(access.requireWriteMember(TRIP_ID, USER_ID)).thenReturn(caller);
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(java.util.Map.of(USER_ID, caller, recipientId, recipientMember));
        when(settlements.existsByTripIdAndFromMemberIdAndToMemberIdAndAmountAndStatus(
                TRIP_ID, USER_ID, recipientId, BigDecimal.valueOf(900), SettlementStatus.PENDING_CONFIRMATION))
                .thenReturn(false);
        when(settlements.save(any(Settlement.class))).thenAnswer(invocation -> {
            Settlement saved = invocation.getArgument(0);
            saved.setId(new ObjectId("64b000000000000000000044"));
            return saved;
        });
        when(access.loadUsersMap(anySet())).thenReturn(java.util.Map.of());

        var response = service.createSettlement(TRIP, USER, request);

        assertEquals(900L, response.getAmount());
        assertEquals(SettlementStatus.PENDING_CONFIRMATION, response.getStatus());
        assertEquals("paid back", response.getNote());
        var savedCaptor = org.mockito.ArgumentCaptor.forClass(Settlement.class);
        verify(settlements).save(savedCaptor.capture());
        assertEquals(USER_ID, savedCaptor.getValue().getFromMemberId());
        assertEquals(recipientId, savedCaptor.getValue().getToMemberId());
        verify(ledger).validateConfirmedSettlement(eq(TRIP_ID), any(Settlement.class));
    }

    @Test
    void confirmsPendingSettlementOnlyForRecipientWhenSenderRemainsMember() {
        String recipient = "64b000000000000000000043";
        String settlementId = "64b000000000000000000044";
        ObjectId recipientId = new ObjectId(recipient);
        ObjectId senderId = new ObjectId("64b000000000000000000045");
        Settlement pending = settlement(settlementId, senderId, recipientId);
        Settlement confirmed = settlement(settlementId, senderId, recipientId);
        confirmed.setStatus(SettlementStatus.CONFIRMED);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(recipient, "userId")).thenReturn(recipientId);
        when(access.parseObjectId(settlementId, "settlementId")).thenReturn(new ObjectId(settlementId));
        when(access.requireTripMember(TRIP_ID, recipientId)).thenReturn(member(TripMember.TripRole.MEMBER));
        when(settlements.findByIdAndTripId(new ObjectId(settlementId), TRIP_ID)).thenReturn(java.util.Optional.of(pending));
        when(access.loadTripMembersMap(TRIP_ID)).thenReturn(java.util.Map.of(senderId, new TripMember()));
        when(mongoTemplate.findAndModify(any(), any(), any(), eq(Settlement.class))).thenReturn(confirmed);
        when(access.loadUsersMap(anySet())).thenReturn(java.util.Map.of());

        var response = service.confirmSettlement(TRIP, settlementId, recipient);

        assertEquals(SettlementStatus.CONFIRMED, response.getStatus());
        assertEquals(900L, response.getAmount());
        verify(ledger).validateConfirmedSettlement(TRIP_ID, pending);
        verify(access).publishFinanceEvent(TRIP_ID, new ObjectId(settlementId), recipientId,
                com.vigo_be.infrastructure.sse.TripEvent.Action.SETTLEMENT_CONFIRMED);
    }

    @Test
    void rejectsPendingSettlementAsRecipient() {
        String settlementId = "64b000000000000000000047";
        ObjectId senderId = new ObjectId("64b000000000000000000048");
        Settlement pending = settlement(settlementId, senderId, USER_ID);
        Settlement rejected = settlement(settlementId, senderId, USER_ID);
        rejected.setStatus(SettlementStatus.REJECTED);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(settlementId, "settlementId")).thenReturn(new ObjectId(settlementId));
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireTripMember(TRIP_ID, USER_ID)).thenReturn(member(TripMember.TripRole.MEMBER));
        when(settlements.findByIdAndTripId(new ObjectId(settlementId), TRIP_ID)).thenReturn(java.util.Optional.of(pending));
        when(mongoTemplate.findAndModify(any(), any(), any(), eq(Settlement.class))).thenReturn(rejected);
        when(access.loadUsersMap(anySet())).thenReturn(java.util.Map.of());

        var response = service.rejectSettlement(TRIP, settlementId, USER);

        assertEquals(SettlementStatus.REJECTED, response.getStatus());
        verify(access).publishFinanceEvent(TRIP_ID, new ObjectId(settlementId), USER_ID,
                com.vigo_be.infrastructure.sse.TripEvent.Action.SETTLEMENT_REJECTED);
    }

    @Test
    void cancelsPendingSettlementAsItsCreator() {
        String settlementId = "64b000000000000000000049";
        ObjectId recipientId = new ObjectId("64b00000000000000000004a");
        Settlement pending = settlement(settlementId, USER_ID, recipientId);
        Settlement cancelled = settlement(settlementId, USER_ID, recipientId);
        cancelled.setStatus(SettlementStatus.CANCELED);
        when(access.parseObjectId(TRIP, "tripId")).thenReturn(TRIP_ID);
        when(access.parseObjectId(settlementId, "settlementId")).thenReturn(new ObjectId(settlementId));
        when(access.parseObjectId(USER, "userId")).thenReturn(USER_ID);
        when(access.requireTripMember(TRIP_ID, USER_ID)).thenReturn(member(TripMember.TripRole.MEMBER));
        when(settlements.findByIdAndTripId(new ObjectId(settlementId), TRIP_ID)).thenReturn(java.util.Optional.of(pending));
        when(mongoTemplate.findAndModify(any(), any(), any(), eq(Settlement.class))).thenReturn(cancelled);

        service.cancelSettlement(TRIP, settlementId, USER);

        verify(access).publishFinanceEvent(TRIP_ID, new ObjectId(settlementId), USER_ID,
                com.vigo_be.infrastructure.sse.TripEvent.Action.SETTLEMENT_CANCELED);
    }

    private TripMember member(TripMember.TripRole role) {
        TripMember member = new TripMember();
        member.setId(new ObjectId("64b000000000000000000046"));
        member.setTripId(TRIP_ID);
        member.setUserId(USER_ID);
        member.setRole(role);
        return member;
    }

    private Settlement settlement(String settlementId, ObjectId fromId, ObjectId toId) {
        Settlement settlement = new Settlement();
        settlement.setId(new ObjectId(settlementId));
        settlement.setTripId(TRIP_ID);
        settlement.setFromMemberId(fromId);
        settlement.setToMemberId(toId);
        settlement.setCreatedBy(fromId);
        settlement.setAmount(BigDecimal.valueOf(900));
        settlement.setStatus(SettlementStatus.PENDING_CONFIRMATION);
        return settlement;
    }
}
