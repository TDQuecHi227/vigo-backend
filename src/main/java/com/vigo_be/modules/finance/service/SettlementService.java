package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.finance.dto.request.CreateSettlementRequest;
import com.vigo_be.modules.finance.dto.response.MemberBalanceResponse;
import com.vigo_be.modules.finance.dto.response.SettlementResponse;
import com.vigo_be.modules.finance.dto.response.SuggestedTransferResponse;
import com.vigo_be.modules.finance.dto.response.TripBalancesResponse;
import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.FinanceMoney;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.model.Settlement.SettlementStatus;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.finance.repository.SettlementRepository;
import com.vigo_be.modules.finance.service.FinanceSplitCalculator.BalanceComputation;
import com.vigo_be.modules.finance.service.FinanceSplitCalculator.MemberBalance;
import com.vigo_be.modules.finance.service.FinanceSplitCalculator.Transfer;
import com.vigo_be.modules.trip.model.Trip;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.user.model.User;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class SettlementService {

    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;
    private final FinanceAccessHelper access;
    private final FinanceSplitCalculator calculator;
    private final MongoTemplate mongoTemplate;
    private final FinanceLedgerService ledger;

    public TripBalancesResponse getBalances(String tripIdStr, String currentUserIdStr) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireTripMember(tripId, userId);
        Trip trip = access.requireTrip(tripId);
        Map<ObjectId, TripMember> members = access.loadTripMembersMap(tripId);
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<Settlement> settlements = settlementRepository.findByTripIdOrderByCreateAtDesc(tripId);

        BalanceComputation computation = calculator.computeBalances(new ArrayList<>(members.keySet()), expenses,
                settlements);
        Set<ObjectId> ids = new HashSet<>();
        for (MemberBalance b : computation.balances()) {
            ids.add(b.userId());
        }
        Map<ObjectId, User> users = access.loadUsersMap(ids);

        long totalSpent = computation.totalSpent();
        long budget = FinanceMoney.toApiBudget(trip.getEstimatedBudget());

        TripBalancesResponse res = new TripBalancesResponse();
        res.setTripId(tripId.toHexString());
        res.setEstimatedBudget(budget);
        res.setTotalSpent(totalSpent);
        res.setRemainingBudget(FinanceMoney.toApiAmount(BigDecimal.valueOf(budget).subtract(BigDecimal.valueOf(totalSpent))));
        List<MemberBalanceResponse> memberResponses = new ArrayList<>();
        for (MemberBalance b : computation.balances()) {
            MemberBalanceResponse m = new MemberBalanceResponse();
            m.setUserId(b.userId().toHexString());
            m.setFullName(access.displayName(users, b.userId()));
            TripMember tm = members.get(b.userId());
            m.setRole(tm != null ? tm.getRole() : null);
            m.setTotalPaid(b.totalPaid());
            m.setTotalShare(b.totalShare());
            m.setConfirmedSent(b.confirmedSent());
            m.setConfirmedReceived(b.confirmedReceived());
            m.setNetBalance(b.netBalance());
            memberResponses.add(m);
            if (b.userId().equals(userId)) {
                res.setMyPaid(b.totalPaid());
                res.setMyShare(b.totalShare());
                res.setMyNetBalance(b.netBalance());
            }
        }
        res.setMembers(memberResponses);
        List<SuggestedTransferResponse> transfers = new ArrayList<>();
        for (Transfer t : computation.transfers()) {
            transfers.add(new SuggestedTransferResponse(t.from().toHexString(), access.displayName(users, t.from()),
                    t.to().toHexString(), access.displayName(users, t.to()), t.amount(),
                    !members.containsKey(t.from()) || !members.containsKey(t.to())));
        }
        res.setSuggestedTransfers(transfers);
        return res;
    }

    public List<SettlementResponse> listSettlements(String tripIdStr, String currentUserIdStr) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireTripMember(tripId, userId);
        List<Settlement> list = settlementRepository.findByTripIdOrderByCreateAtDesc(tripId);
        Set<ObjectId> members = access.loadTripMembersMap(tripId).keySet();
        Set<ObjectId> ids = new HashSet<>();
        for (Settlement s : list) {
            ids.add(s.getFromMemberId());
            ids.add(s.getToMemberId());
        }
        Map<ObjectId, User> users = access.loadUsersMap(ids);
        List<SettlementResponse> result = new ArrayList<>();
        for (Settlement s : list) {
            result.add(toResponse(s, users, members));
        }
        return result;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public SettlementResponse createSettlement(String tripIdStr, String currentUserIdStr,
            CreateSettlementRequest request) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        TripMember caller = access.requireWriteMember(tripId, userId);

        ObjectId fromId = (request.getFromMemberId() == null || request.getFromMemberId().isBlank()) ? userId
                : access.parseObjectId(request.getFromMemberId(), "fromMemberId");
        if (caller.getRole() != TripRole.ORGANIZER && !fromId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Bạn chỉ có thể ghi nhận giao dịch chuyển tiền của chính mình");
        }
        ObjectId toId = access.parseObjectId(request.getToMemberId(), "toMemberId");
        if (fromId.equals(toId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Người chuyển và người nhận không được trùng nhau");
        }
        long amountInVnd = FinanceMoney.requireValidAmount(request.getAmount());
        access.acquireWriteGuard(tripId);
        caller = access.requireWriteMember(tripId, userId);
        if (caller.getRole() != TripRole.ORGANIZER && !fromId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Bạn chỉ có thể ghi nhận giao dịch chuyển tiền của chính mình");
        }
        Map<ObjectId, TripMember> members = access.loadTripMembersMap(tripId);
        if (!members.containsKey(fromId) || !members.containsKey(toId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Người chuyển hoặc người nhận không thuộc chuyến đi");
        }
        BigDecimal amount = BigDecimal.valueOf(amountInVnd);
        if (settlementRepository.existsByTripIdAndFromMemberIdAndToMemberIdAndAmountAndStatus(tripId, fromId, toId,
                amount, SettlementStatus.PENDING_CONFIRMATION)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Đã có yêu cầu quyết toán tương tự đang chờ xác nhận");
        }
        Instant now = Instant.now();
        Settlement s = new Settlement();
        s.setTripId(tripId);
        s.setFromMemberId(fromId);
        s.setToMemberId(toId);
        s.setAmount(amount);
        s.setStatus(SettlementStatus.PENDING_CONFIRMATION);
        s.setCreateAt(now);
        s.setUpdatedAt(now);
        s.setCreatedBy(userId);
        String note = request.getNote() == null ? null : request.getNote().strip();
        s.setNote(note == null || note.isEmpty() ? null : note);
        ledger.validateConfirmedSettlement(tripId, s);
        Settlement saved = settlementRepository.save(s);
        access.publishFinanceEvent(tripId, saved.getId(), userId, TripEvent.Action.SETTLEMENT_CREATED);
        return toResponse(saved, access.loadUsersMap(Set.of(fromId, toId)), members.keySet());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public SettlementResponse confirmSettlement(String tripIdStr, String settlementIdStr, String currentUserIdStr) {
        return toResponse(resolve(tripIdStr, settlementIdStr, currentUserIdStr, SettlementStatus.CONFIRMED,
                "Chỉ người nhận tiền mới có quyền xác nhận quyết toán này", TripEvent.Action.SETTLEMENT_CONFIRMED));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public SettlementResponse rejectSettlement(String tripIdStr, String settlementIdStr, String currentUserIdStr) {
        return toResponse(resolve(tripIdStr, settlementIdStr, currentUserIdStr, SettlementStatus.REJECTED,
                "Chỉ người nhận tiền mới có quyền từ chối quyết toán này", TripEvent.Action.SETTLEMENT_REJECTED));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void cancelSettlement(String tripIdStr, String settlementIdStr, String currentUserIdStr) {
        resolve(tripIdStr, settlementIdStr, currentUserIdStr, SettlementStatus.CANCELED,
                "Chỉ người tạo mới có quyền hủy yêu cầu quyết toán này", TripEvent.Action.SETTLEMENT_CANCELED);
    }

    private Settlement resolve(String tripIdStr, String settlementIdStr, String currentUserIdStr,
            SettlementStatus target, String forbiddenMessage, TripEvent.Action action) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId settlementId = access.parseObjectId(settlementIdStr, "settlementId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireTripMember(tripId, userId);
        access.acquireWriteGuard(tripId);
        access.requireTripMember(tripId, userId);
        Settlement s = settlementRepository.findByIdAndTripId(settlementId, tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu quyết toán"));
        boolean canceling = target == SettlementStatus.CANCELED;
        ObjectId authorizedUser = canceling ? s.getCreatedBy() : s.getToMemberId();
        if (!userId.equals(authorizedUser)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        if (s.getStatus() != SettlementStatus.PENDING_CONFIRMATION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Yêu cầu quyết toán này đã được xử lý trước đó");
        }
        if (target == SettlementStatus.CONFIRMED) {
            if (!access.loadTripMembersMap(tripId).containsKey(s.getFromMemberId())) {
                throw new FinanceRuleException(HttpStatus.CONFLICT, "SETTLEMENT_MEMBER_LEFT",
                        "Người chuyển đã rời chuyến. Yêu cầu quyết toán cần được xử lý riêng.");
            }
            FinanceMoney.toApiAmount(s.getAmount());
            ledger.validateConfirmedSettlement(tripId, s);
        }
        Instant now = Instant.now();
        Query query = Query.query(Criteria.where("_id").is(settlementId)
                .and("tripId").is(tripId)
                .and(canceling ? "createdBy" : "toMemberId").is(userId)
                .and("status").is(SettlementStatus.PENDING_CONFIRMATION));
        Update update = new Update()
                .set("status", target)
                .set("updatedAt", now);
        if (target == SettlementStatus.CONFIRMED) {
            update.set("confirmAt", now);
        }
        Settlement saved = mongoTemplate.findAndModify(query, update,
                FindAndModifyOptions.options().returnNew(true), Settlement.class);
        if (saved == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Yêu cầu quyết toán này đã được xử lý trước đó");
        }
        access.publishFinanceEvent(tripId, saved.getId(), userId, action);
        return saved;
    }

    private SettlementResponse toResponse(Settlement settlement) {
        return toResponse(settlement, access.loadUsersMap(Set.of(settlement.getFromMemberId(), settlement.getToMemberId())),
                Set.of());
    }

    private SettlementResponse toResponse(Settlement s, Map<ObjectId, User> users, Set<ObjectId> members) {
        SettlementResponse r = new SettlementResponse();
        r.setId(s.getId().toHexString());
        r.setTripId(s.getTripId().toHexString());
        r.setFromMemberId(s.getFromMemberId().toHexString());
        r.setFromMemberName(access.displayName(users, s.getFromMemberId()));
        r.setToMemberId(s.getToMemberId().toHexString());
        r.setToMemberName(access.displayName(users, s.getToMemberId()));
        r.setCreatedBy(s.getCreatedBy() != null ? s.getCreatedBy().toHexString() : null);
        r.setAmount(FinanceMoney.toApiAmount(s.getAmount()));
        r.setStatus(s.getStatus());
        r.setRequiresManualResolution(s.getStatus() == SettlementStatus.PENDING_CONFIRMATION
                && (!members.contains(s.getFromMemberId()) || !members.contains(s.getToMemberId())));
        r.setNote(s.getNote());
        r.setCreateAt(s.getCreateAt());
        r.setConfirmAt(s.getConfirmAt());
        r.setUpdatedAt(s.getUpdatedAt());
        return r;
    }
}
