package com.vigo_be.modules.finance.service;

import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.exception.FinanceRuleException;
import com.vigo_be.modules.finance.model.FinanceMoney;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.model.embedded.ExpenseShare;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FinanceSplitCalculatorTest {

    private final FinanceSplitCalculator calculator = new FinanceSplitCalculator();

    @Test
    void equalSplitDistributesRemainderAndPreservesTotal() {
        ObjectId first = new ObjectId("64b000000000000000000001");
        ObjectId second = new ObjectId("64b000000000000000000002");
        ObjectId third = new ObjectId("64b000000000000000000003");

        List<ExpenseShare> shares = calculator.calculateShares(
                10L,
                Expense.SplitMethod.EQUAL,
                List.of(first, second, third));

        assertEquals(List.of(first, second, third), shares.stream().map(ExpenseShare::getMemberId).toList());
        assertEquals(List.of(4L, 3L, 3L), shares.stream().map(share -> share.getAmount().longValue()).toList());
        assertEquals(10L, shares.stream().mapToLong(share -> share.getAmount().longValue()).sum());
    }

    @Test
    void equalSplitRemovesDuplicateParticipantsBeforeDividing() {
        ObjectId first = new ObjectId("64b000000000000000000001");
        ObjectId second = new ObjectId("64b000000000000000000002");

        List<ExpenseShare> shares = calculator.calculateShares(
                5L,
                Expense.SplitMethod.EQUAL,
                List.of(first, first, second));

        assertEquals(2, shares.size());
        assertEquals(List.of(3L, 2L), shares.stream().map(share -> share.getAmount().longValue()).toList());
        assertEquals(5L, shares.stream().mapToLong(share -> share.getAmount().longValue()).sum());
    }

    @Test
    void calculateSharesRejectsZeroOrNegativeAmount() {
        ObjectId member = new ObjectId("64b000000000000000000001");

        FinanceRuleException zero = assertThrows(FinanceRuleException.class,
                () -> calculator.calculateShares(0L, Expense.SplitMethod.EQUAL, List.of(member)));
        FinanceRuleException negative = assertThrows(FinanceRuleException.class,
                () -> calculator.calculateShares(-1L, Expense.SplitMethod.EQUAL, List.of(member)));

        assertEquals(HttpStatus.BAD_REQUEST, zero.getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, negative.getStatus());
    }

    @Test
    void acceptsExpenseAmountAtTheBusinessLimitAndRejectsOneDollarAboveIt() {
        List<ObjectId> members = List.of(
                new ObjectId("64b000000000000000000001"),
                new ObjectId("64b000000000000000000002"),
                new ObjectId("64b000000000000000000003"));
        long maximum = FinanceMoney.MAX_EXPENSE_AMOUNT;

        List<ExpenseShare> belowLimit = calculator.calculateShares(
                maximum - 1, Expense.SplitMethod.EQUAL, members);
        List<ExpenseShare> atLimit = calculator.calculateShares(
                maximum, Expense.SplitMethod.EQUAL, members);

        assertEquals(maximum - 1, belowLimit.stream().mapToLong(share -> share.getAmount().longValueExact()).sum());
        assertEquals(maximum, atLimit.stream().mapToLong(share -> share.getAmount().longValueExact()).sum());
        FinanceRuleException exception = assertThrows(FinanceRuleException.class,
                () -> calculator.calculateShares(maximum + 1, Expense.SplitMethod.EQUAL, members));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void calculateSharesRejectsEmptyParticipants() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> calculator.calculateShares(100L, Expense.SplitMethod.EQUAL, List.of()));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void confirmedSettlementChangesBalancesButPendingSettlementDoesNot() {
        ObjectId payer = new ObjectId("64b000000000000000000001");
        ObjectId participant = new ObjectId("64b000000000000000000002");
        Expense expense = expense(payer, 100L, share(payer, 50L), share(participant, 50L));
        Settlement pending = settlement(participant, payer, 20L, Settlement.SettlementStatus.PENDING_CONFIRMATION);

        FinanceSplitCalculator.BalanceComputation beforeConfirmation = calculator.computeBalances(
                List.of(payer, participant), List.of(expense), List.of(pending));

        assertEquals(List.of(50L, -50L), beforeConfirmation.balances().stream()
                .map(FinanceSplitCalculator.MemberBalance::netBalance).toList());
        assertEquals(50L, beforeConfirmation.transfers().get(0).amount());

        pending.setStatus(Settlement.SettlementStatus.CONFIRMED);
        FinanceSplitCalculator.BalanceComputation afterConfirmation = calculator.computeBalances(
                List.of(payer, participant), List.of(expense), List.of(pending));

        assertEquals(List.of(30L, -30L), afterConfirmation.balances().stream()
                .map(FinanceSplitCalculator.MemberBalance::netBalance).toList());
        assertEquals(participant, afterConfirmation.transfers().get(0).from());
        assertEquals(payer, afterConfirmation.transfers().get(0).to());
        assertEquals(30L, afterConfirmation.transfers().get(0).amount());
        assertEquals(0L, afterConfirmation.balances().stream()
                .mapToLong(FinanceSplitCalculator.MemberBalance::netBalance).sum());
    }

    private Expense expense(ObjectId payerId, long amount, ExpenseShare... shares) {
        Expense expense = new Expense();
        expense.setPayerId(payerId);
        expense.setAmount(BigDecimal.valueOf(amount));
        expense.setShares(List.of(shares));
        return expense;
    }

    private ExpenseShare share(ObjectId memberId, long amount) {
        ExpenseShare share = new ExpenseShare();
        share.setMemberId(memberId);
        share.setAmount(BigDecimal.valueOf(amount));
        return share;
    }

    private Settlement settlement(ObjectId from, ObjectId to, long amount,
                                  Settlement.SettlementStatus status) {
        Settlement settlement = new Settlement();
        settlement.setFromMemberId(from);
        settlement.setToMemberId(to);
        settlement.setAmount(BigDecimal.valueOf(amount));
        settlement.setStatus(status);
        return settlement;
    }
}
