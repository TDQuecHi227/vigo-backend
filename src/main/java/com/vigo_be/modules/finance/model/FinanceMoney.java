package com.vigo_be.modules.finance.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.vigo_be.modules.finance.exception.FinanceRuleException;
import org.springframework.http.HttpStatus;

public final class FinanceMoney {
    // JSON clients can represent every integer in this range exactly.
    public static final long MAX_AMOUNT = 9_007_199_254_740_991L;
    private static final BigDecimal LIMIT = BigDecimal.valueOf(MAX_AMOUNT);

    private FinanceMoney() {
    }

    public static void requireValidAmount(Long amount) {
        if (amount == null || amount <= 0 || amount > MAX_AMOUNT) {
            throw new FinanceRuleException(HttpStatus.BAD_REQUEST, "INVALID_FINANCE_AMOUNT",
                    "Số tiền phải từ 1 đến " + MAX_AMOUNT + " VND.");
        }
    }

    public static void requireValidBudget(BigDecimal budget) {
        if (budget != null && (budget.signum() < 0 || budget.compareTo(LIMIT) > 0)) {
            throw new FinanceRuleException(HttpStatus.BAD_REQUEST, "INVALID_TRIP_BUDGET",
                    "Ngân sách chuyến đi phải từ 0 đến " + MAX_AMOUNT + " VND.");
        }
    }

    public static long toApiBudget(BigDecimal budget) {
        if (budget == null) {
            return 0L;
        }
        if (budget.signum() < 0 || budget.compareTo(LIMIT) > 0) {
            throw amountOutOfRange();
        }
        // The balances API has always reported the budget in whole VND.
        return budget.setScale(0, RoundingMode.DOWN).longValueExact();
    }

    public static long toApiAmount(BigDecimal amount) {
        if (amount.abs().compareTo(LIMIT) <= 0 && amount.stripTrailingZeros().scale() <= 0) {
            return amount.longValueExact();
        }
        throw amountOutOfRange();
    }

    private static FinanceRuleException amountOutOfRange() {
        return new FinanceRuleException(HttpStatus.CONFLICT, "FINANCE_AMOUNT_OUT_OF_RANGE",
                "Số tiền hoặc số dư vượt giới hạn " + MAX_AMOUNT + " VND hoặc không phải số nguyên VND.");
    }
}
