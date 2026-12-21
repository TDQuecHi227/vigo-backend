package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vigo_be.infrastructure.sse.TripEvent;
import com.vigo_be.modules.finance.dto.request.CreateExpenseRequest;
import com.vigo_be.modules.finance.dto.request.ExpenseShareRequest;
import com.vigo_be.modules.finance.dto.request.UpdateExpenseRequest;
import com.vigo_be.modules.finance.dto.response.ExpenseResponse;
import com.vigo_be.modules.finance.dto.response.ExpenseShareResponse;
import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.FinanceMoney;
import com.vigo_be.modules.finance.model.embedded.ExpenseShare;
import com.vigo_be.modules.finance.repository.ExpenseRepository;
import com.vigo_be.modules.trip.model.TripMember;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.user.model.User;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final FinanceAccessHelper access;
    private final FinanceSplitCalculator calculator;
    private final FinanceLedgerService ledger;

    public List<ExpenseResponse> listExpenses(String tripIdStr, String currentUserIdStr) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireTripMember(tripId, userId);
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        Map<ObjectId, User> users = access.loadUsersMap(collectUserIds(expenses));
        List<ExpenseResponse> result = new ArrayList<>();
        for (Expense e : expenses) {
            result.add(toResponse(e, users));
        }
        return result;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ExpenseResponse createExpense(String tripIdStr, String currentUserIdStr, CreateExpenseRequest request) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireWriteMember(tripId, userId);
        access.acquireWriteGuard(tripId);
        access.requireWriteMember(tripId, userId);

        Expense expense = new Expense();
        expense.setTripId(tripId);
        expense.setCreatedBy(userId);
        Instant now = Instant.now();
        expense.setCreatedAt(now);
        long amount = FinanceMoney.requireValidAmount(request.getAmount());
        FinanceMoney.requireValidExpenseAmount(amount);
        Set<ObjectId> members = access.loadTripMembersMap(tripId).keySet();
        apply(expense, tripId, userId, request.getDescription(), amount, request.getPayerId(),
                request.getSplitMethod(), request.getCategory(), request.getExpenseDate(),
                request.getItineraryItemId(), request.getParticipantIds(), request.getShares(), members, now);
        ledger.validateExpenseChange(tripId, null, expense, members);
        Expense saved = expenseRepository.save(expense);
        access.publishFinanceEvent(tripId, saved.getId(), userId, TripEvent.Action.EXPENSE_CREATED);
        return toResponse(saved, access.loadUsersMap(collectUserIds(List.of(saved))));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ExpenseResponse updateExpense(String tripIdStr, String expenseIdStr, String currentUserIdStr,
            UpdateExpenseRequest request) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId expenseId = access.parseObjectId(expenseIdStr, "expenseId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireWriteMember(tripId, userId);
        access.acquireWriteGuard(tripId);
        TripMember caller = access.requireWriteMember(tripId, userId);
        Expense expense = loadEditable(tripId, expenseId, userId, caller,
                "Chỉ người tạo, người chi hoặc Trưởng nhóm mới có quyền chỉnh sửa khoản chi này");
        long amount = FinanceMoney.requireValidAmount(request.getAmount());
        FinanceMoney.requireValidExpenseAmount(amount);
        Set<ObjectId> members = access.loadTripMembersMap(tripId).keySet();
        apply(expense, tripId, userId, request.getDescription(), amount, request.getPayerId(),
                request.getSplitMethod(), request.getCategory(), request.getExpenseDate(),
                request.getItineraryItemId(), request.getParticipantIds(), request.getShares(), members, Instant.now());
        ledger.validateExpenseChange(tripId, expenseId, expense, members);
        Expense saved = expenseRepository.save(expense);
        access.publishFinanceEvent(tripId, saved.getId(), userId, TripEvent.Action.EXPENSE_UPDATED);
        return toResponse(saved, access.loadUsersMap(collectUserIds(List.of(saved))));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void deleteExpense(String tripIdStr, String expenseIdStr, String currentUserIdStr) {
        ObjectId tripId = access.parseObjectId(tripIdStr, "tripId");
        ObjectId expenseId = access.parseObjectId(expenseIdStr, "expenseId");
        ObjectId userId = access.parseObjectId(currentUserIdStr, "userId");
        access.requireWriteMember(tripId, userId);
        access.acquireWriteGuard(tripId);
        TripMember caller = access.requireWriteMember(tripId, userId);
        Expense expense = loadEditable(tripId, expenseId, userId, caller,
                "Chỉ người tạo, người chi hoặc Trưởng nhóm mới có quyền xóa khoản chi này");
        ledger.validateExpenseChange(tripId, expenseId, null, access.loadTripMembersMap(tripId).keySet());
        expenseRepository.delete(expense);
        access.publishFinanceEvent(tripId, expenseId, userId, TripEvent.Action.EXPENSE_DELETED);
    }

    private Expense loadEditable(ObjectId tripId, ObjectId expenseId, ObjectId userId, TripMember caller,
            String forbiddenMessage) {
        Expense expense = expenseRepository.findByIdAndTripId(expenseId, tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khoản chi"));
        boolean allowed = caller.getRole() == TripRole.ORGANIZER || userId.equals(expense.getCreatedBy())
                || userId.equals(expense.getPayerId());
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        return expense;
    }

    private void apply(Expense expense, ObjectId tripId, ObjectId userId, String description, Long amount,
            String payerIdStr, Expense.SplitMethod method, Expense.ExpenseCategory category, Instant expenseDate,
            String itineraryItemIdStr, List<String> participantIds, List<ExpenseShareRequest> shareRequests,
            Set<ObjectId> members, Instant now) {
        FinanceMoney.requireValidExpenseAmount(amount);
        ObjectId payerId = (payerIdStr == null || payerIdStr.isBlank()) ? userId
                : access.parseObjectId(payerIdStr, "payerId");
        if (!members.contains(payerId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Người chi không thuộc chuyến đi");
        }

        List<ObjectId> equalIds = new ArrayList<>();
        if (participantIds != null && !participantIds.isEmpty()) {
            for (String p : participantIds) {
                equalIds.add(access.parseObjectId(p, "participantId"));
            }
        } else if (shareRequests != null && !shareRequests.isEmpty()) {
            for (ExpenseShareRequest s : shareRequests) {
                equalIds.add(access.parseObjectId(s.getMemberId(), "memberId"));
            }
        } else {
            equalIds.addAll(members);
        }
        for (ObjectId id : equalIds) {
            if (!members.contains(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Người tham gia chia tiền không thuộc chuyến đi");
            }
        }
        Expense.SplitMethod resolvedMethod = method != null ? method : Expense.SplitMethod.EQUAL;
        List<ExpenseShare> shares = calculator.calculateShares(amount, resolvedMethod, equalIds);

        expense.setDescription(description.strip());
        expense.setAmount(BigDecimal.valueOf(amount));
        expense.setPayerId(payerId);
        expense.setSplitMethod(resolvedMethod);
        expense.setShares(shares);
        expense.setCategory(category != null ? category : Expense.ExpenseCategory.OTHER);
        expense.setExpenseDate(expenseDate != null ? expenseDate : now);
        expense.setItineraryItemId(resolveItineraryItemId(tripId, expense.getItineraryItemId(), itineraryItemIdStr));
        expense.setUpdatedAt(now);
    }

    private ObjectId resolveItineraryItemId(ObjectId tripId, ObjectId previousItemId, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        ObjectId itemId = access.parseObjectId(value, "itineraryItemId");
        var days = access.requireTrip(tripId).getItineraryDays();
        if (days == null || days.stream().filter(day -> day.getItems() != null)
                .flatMap(day -> day.getItems().stream()).noneMatch(item -> itemId.equals(item.getId()))) {
            // Một khoản chi cũ có thể trỏ tới hoạt động đã bị xóa trước khi có luồng dọn dữ liệu.
            if (itemId.equals(previousItemId)) {
                return null;
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hoạt động trong chuyến đi.");
        }
        return itemId;
    }

    private Set<ObjectId> collectUserIds(List<Expense> expenses) {
        Set<ObjectId> ids = new HashSet<>();
        for (Expense e : expenses) {
            if (e.getPayerId() != null) {
                ids.add(e.getPayerId());
            }
            if (e.getCreatedBy() != null) {
                ids.add(e.getCreatedBy());
            }
            if (e.getShares() != null) {
                for (ExpenseShare s : e.getShares()) {
                    ids.add(s.getMemberId());
                }
            }
        }
        return ids;
    }

    private ExpenseResponse toResponse(Expense e, Map<ObjectId, User> users) {
        ExpenseResponse r = new ExpenseResponse();
        r.setId(e.getId().toHexString());
        r.setTripId(e.getTripId().toHexString());
        r.setPayerId(e.getPayerId().toHexString());
        r.setPayerName(access.displayName(users, e.getPayerId()));
        r.setCreatedBy(e.getCreatedBy() != null ? e.getCreatedBy().toHexString() : null);
        r.setDescription(e.getDescription());
        r.setAmount(FinanceMoney.toApiAmount(e.getAmount()));
        r.setSplitMethod(e.getSplitMethod());
        r.setCategory(e.getCategory() != null ? e.getCategory() : Expense.ExpenseCategory.OTHER);
        r.setExpenseDate(e.getExpenseDate() != null ? e.getExpenseDate() : e.getCreatedAt());
        r.setItineraryItemId(e.getItineraryItemId() != null ? e.getItineraryItemId().toHexString() : null);
        r.setCreatedAt(e.getCreatedAt());
        r.setUpdatedAt(e.getUpdatedAt());
        List<ExpenseShareResponse> shares = new ArrayList<>();
        if (e.getShares() != null) {
            for (ExpenseShare s : e.getShares()) {
                shares.add(new ExpenseShareResponse(s.getMemberId().toHexString(),
                        access.displayName(users, s.getMemberId()), FinanceMoney.toApiAmount(s.getAmount()), s.getRatio()));
            }
        }
        r.setShares(shares);
        return r;
    }
}
