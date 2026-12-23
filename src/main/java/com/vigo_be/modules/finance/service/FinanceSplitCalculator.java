package com.vigo_be.modules.finance.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

import com.vigo_be.modules.finance.model.Expense;
import com.vigo_be.modules.finance.model.FinanceMoney;
import com.vigo_be.modules.finance.model.Settlement;
import com.vigo_be.modules.finance.model.embedded.ExpenseShare;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Toàn bộ phép tính tiền dùng số nguyên VND, xác định (deterministic) để
 * sum(shares) == amount và sum(netBalance) == 0.
 */
@Component
public class FinanceSplitCalculator {

    private static final int OPTIMAL_TRANSFER_MEMBER_LIMIT = 15;

    public record MemberBalance(ObjectId userId, long totalPaid, long totalShare, long confirmedSent,
            long confirmedReceived, long netBalance) {
    }

    public record Transfer(ObjectId from, ObjectId to, long amount) {
    }

    public record BalanceComputation(List<MemberBalance> balances, List<Transfer> transfers, long totalSpent) {
    }

    private static final class Account {
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal share = BigDecimal.ZERO;
        private BigDecimal sent = BigDecimal.ZERO;
        private BigDecimal received = BigDecimal.ZERO;

        private BigDecimal netBalance() {
            return paid.subtract(share).add(sent).subtract(received);
        }

        private MemberBalance toMemberBalance(ObjectId userId) {
            return new MemberBalance(userId, FinanceMoney.toApiAmount(paid), FinanceMoney.toApiAmount(share),
                    FinanceMoney.toApiAmount(sent), FinanceMoney.toApiAmount(received),
                    FinanceMoney.toApiAmount(netBalance()));
        }
    }

    record Ledger(Map<ObjectId, Account> accounts, BigDecimal totalSpent) {
        BigDecimal netBalance(ObjectId userId) {
            Account account = accounts.get(userId);
            return account == null ? BigDecimal.ZERO : account.netBalance();
        }

        List<MemberBalance> toMemberBalances() {
            return accounts.entrySet().stream()
                    .map(entry -> entry.getValue().toMemberBalance(entry.getKey()))
                    .toList();
        }

        void validateApiAmounts() {
            FinanceMoney.toApiAmount(totalSpent);
            accounts.forEach((id, account) -> account.toMemberBalance(id));
        }
    }

    public List<ExpenseShare> calculateShares(long totalAmount, Expense.SplitMethod method,
            List<ObjectId> participantIds) {
        FinanceMoney.requireValidExpenseAmount(totalAmount);
        if (method != null && method != Expense.SplitMethod.EQUAL) {
            throw bad("Phương thức chia tiền không hợp lệ");
        }
        return equal(totalAmount, participantIds);
    }

    private List<ExpenseShare> equal(long total, List<ObjectId> participants) {
        if (participants == null || participants.isEmpty()) {
            throw bad("Cần ít nhất một người tham gia chia tiền");
        }
        List<ObjectId> ids = new ArrayList<>(new LinkedHashSet<>(participants));
        int n = ids.size();
        long base = total / n;
        long rem = total % n;
        double ratio = Math.round(10000.0 / n) / 100.0;
        List<ExpenseShare> shares = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ExpenseShare s = new ExpenseShare();
            s.setMemberId(ids.get(i));
            s.setAmount(BigDecimal.valueOf(base + (i < rem ? 1 : 0)));
            s.setRatio(ratio);
            shares.add(s);
        }
        return shares;
    }

    public BalanceComputation computeBalances(List<ObjectId> orderedMemberIds, List<Expense> expenses,
            List<Settlement> settlements) {
        Ledger ledger = summarize(orderedMemberIds, expenses, settlements);
        long totalSpent = FinanceMoney.toApiAmount(ledger.totalSpent());
        List<MemberBalance> balances = ledger.toMemberBalances();
        List<MemberBalance> nonZero = balances.stream().filter(balance -> balance.netBalance() != 0).toList();
        List<Transfer> transfers;
        if (nonZero.isEmpty()) {
            transfers = List.of();
        } else if (nonZero.size() <= OPTIMAL_TRANSFER_MEMBER_LIMIT
                && nonZero.stream().mapToLong(MemberBalance::netBalance).sum() == 0) {
            // The member limit and the per-member amount cap keep all subset sums within long range.
            transfers = optimalTransfers(nonZero);
        } else {
            transfers = greedyTransfers(nonZero);
        }
        return new BalanceComputation(balances, transfers, totalSpent);
    }

    Ledger summarize(List<ObjectId> orderedMemberIds, List<Expense> expenses, List<Settlement> settlements) {
        Map<ObjectId, Account> accounts = new LinkedHashMap<>();
        for (ObjectId id : orderedMemberIds) {
            accounts.computeIfAbsent(id, key -> new Account());
        }
        BigDecimal totalSpent = BigDecimal.ZERO;
        for (Expense e : expenses) {
            Account payer = accounts.computeIfAbsent(e.getPayerId(), key -> new Account());
            payer.paid = payer.paid.add(e.getAmount());
            totalSpent = totalSpent.add(e.getAmount());
            if (e.getShares() != null) {
                for (ExpenseShare s : e.getShares()) {
                    Account participant = accounts.computeIfAbsent(s.getMemberId(), key -> new Account());
                    participant.share = participant.share.add(s.getAmount());
                }
            }
        }
        for (Settlement s : settlements) {
            if (s.getStatus() != Settlement.SettlementStatus.CONFIRMED) {
                continue;
            }
            Account sender = accounts.computeIfAbsent(s.getFromMemberId(), key -> new Account());
            sender.sent = sender.sent.add(s.getAmount());
            Account recipient = accounts.computeIfAbsent(s.getToMemberId(), key -> new Account());
            recipient.received = recipient.received.add(s.getAmount());
        }
        return new Ledger(accounts, totalSpent);
    }

    private List<Transfer> optimalTransfers(List<MemberBalance> nonZero) {
        List<MemberBalance> sorted = new ArrayList<>(nonZero);
        sorted.sort(Comparator.comparing(m -> m.userId().toHexString()));
        int n = sorted.size();
        int totalMasks = 1 << n;
        int fullMask = totalMasks - 1;
        long[] bal = new long[n];
        for (int i = 0; i < n; i++) {
            bal[i] = sorted.get(i).netBalance();
        }
        long[] subsetSum = new long[totalMasks];
        for (int mask = 1; mask < totalMasks; mask++) {
            int lsb = mask & -mask;
            subsetSum[mask] = subsetSum[mask ^ lsb] + bal[Integer.numberOfTrailingZeros(lsb)];
        }
        int[] dp = new int[totalMasks];
        int[] choice = new int[totalMasks];
        for (int mask = 1; mask < totalMasks; mask++) {
            if (subsetSum[mask] != 0) {
                continue;
            }
            dp[mask] = 1;
            choice[mask] = mask;
            int maxPossible = Integer.bitCount(mask) / 2;
            if (maxPossible <= 1) {
                continue;
            }
            int lsb = mask & -mask;
            int rest = mask ^ lsb;
            for (int subRest = (rest - 1) & rest; subRest > 0; subRest = (subRest - 1) & rest) {
                int sub = subRest | lsb;
                if (subsetSum[sub] == 0) {
                    int candidate = dp[sub] + dp[mask ^ sub];
                    if (candidate > dp[mask]) {
                        dp[mask] = candidate;
                        choice[mask] = sub;
                        if (candidate == maxPossible) {
                            break;
                        }
                    }
                }
            }
        }
        List<Integer> groups = new ArrayList<>();
        collectZeroSumGroups(fullMask, choice, groups);
        List<Transfer> transfers = new ArrayList<>();
        for (int groupMask : groups) {
            List<MemberBalance> groupMembers = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if ((groupMask & (1 << i)) != 0) {
                    groupMembers.add(sorted.get(i));
                }
            }
            transfers.addAll(greedyTransfers(groupMembers));
        }
        transfers.sort(Comparator.comparingLong(Transfer::amount).reversed()
                .thenComparing(t -> t.from().toHexString())
                .thenComparing(t -> t.to().toHexString()));
        return transfers;
    }

    private void collectZeroSumGroups(int mask, int[] choice, List<Integer> groups) {
        if (choice[mask] == mask) {
            groups.add(mask);
            return;
        }
        collectZeroSumGroups(choice[mask], choice, groups);
        collectZeroSumGroups(mask ^ choice[mask], choice, groups);
    }

    private List<Transfer> greedyTransfers(List<MemberBalance> nonZero) {
        PriorityQueue<Object[]> creditors = new PriorityQueue<>(queueOrder());
        PriorityQueue<Object[]> debtors = new PriorityQueue<>(queueOrder());
        for (MemberBalance m : nonZero) {
            if (m.netBalance() > 0) {
                creditors.add(new Object[] { m.userId(), m.netBalance() });
            } else if (m.netBalance() < 0) {
                debtors.add(new Object[] { m.userId(), -m.netBalance() });
            }
        }
        List<Transfer> transfers = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            Object[] d = debtors.poll();
            Object[] c = creditors.poll();
            long amount = Math.min((long) d[1], (long) c[1]);
            transfers.add(new Transfer((ObjectId) d[0], (ObjectId) c[0], amount));
            d[1] = (long) d[1] - amount;
            c[1] = (long) c[1] - amount;
            if ((long) d[1] > 0) {
                debtors.add(d);
            }
            if ((long) c[1] > 0) {
                creditors.add(c);
            }
        }
        return transfers;
    }

    private Comparator<Object[]> queueOrder() {
        return (x, y) -> {
            int cmp = Long.compare((long) y[1], (long) x[1]);
            if (cmp != 0) {
                return cmp;
            }
            return ((ObjectId) x[0]).toHexString().compareTo(((ObjectId) y[0]).toHexString());
        };
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
