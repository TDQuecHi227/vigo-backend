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

    public record BalanceComputation(List<MemberBalance> balances, List<Transfer> transfers) {
    }

    public List<ExpenseShare> calculateShares(long totalAmount, Expense.SplitMethod method,
            List<ObjectId> participantIds) {
        if (totalAmount <= 0) {
            throw bad("Số tiền phải lớn hơn 0");
        }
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
        Map<ObjectId, long[]> acc = new LinkedHashMap<>(); // paid, share, sent, received
        for (ObjectId id : orderedMemberIds) {
            acc.computeIfAbsent(id, k -> new long[4]);
        }
        for (Expense e : expenses) {
            long[] payer = acc.computeIfAbsent(e.getPayerId(), k -> new long[4]);
            payer[0] += e.getAmount().longValue();
            if (e.getShares() != null) {
                for (ExpenseShare s : e.getShares()) {
                    acc.computeIfAbsent(s.getMemberId(), k -> new long[4])[1] += s.getAmount().longValue();
                }
            }
        }
        for (Settlement s : settlements) {
            if (s.getStatus() != Settlement.SettlementStatus.CONFIRMED) {
                continue;
            }
            acc.computeIfAbsent(s.getFromMemberId(), k -> new long[4])[2] += s.getAmount().longValue();
            acc.computeIfAbsent(s.getToMemberId(), k -> new long[4])[3] += s.getAmount().longValue();
        }
        List<MemberBalance> balances = new ArrayList<>();
        List<MemberBalance> nonZero = new ArrayList<>();
        long totalSum = 0;
        for (Map.Entry<ObjectId, long[]> en : acc.entrySet()) {
            long[] a = en.getValue();
            long net = a[0] - a[1] + a[2] - a[3];
            MemberBalance mb = new MemberBalance(en.getKey(), a[0], a[1], a[2], a[3], net);
            balances.add(mb);
            if (net != 0) {
                nonZero.add(mb);
                totalSum += net;
            }
        }
        List<Transfer> transfers;
        if (nonZero.isEmpty()) {
            transfers = List.of();
        } else if (nonZero.size() <= OPTIMAL_TRANSFER_MEMBER_LIMIT && totalSum == 0) {
            transfers = optimalTransfers(nonZero);
        } else {
            transfers = greedyTransfers(nonZero);
        }
        return new BalanceComputation(balances, transfers);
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
