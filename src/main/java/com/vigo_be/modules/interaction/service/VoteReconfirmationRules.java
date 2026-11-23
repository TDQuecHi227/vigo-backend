package com.vigo_be.modules.interaction.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.vigo_be.modules.interaction.dto.response.VoteNextAction;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import org.bson.types.ObjectId;

/** Tính hành động tiếp theo từ phiếu hợp lệ; chuyển vòng do VoteLifecycleService thực hiện. */
final class VoteReconfirmationRules {

    private VoteReconfirmationRules() {
    }

    static VoteNextAction nextAction(Vote root, List<VoteBallot> ballots) {
        if (ballots.isEmpty()) {
            if (Boolean.TRUE.equals(root.getNoBallotRetryUsed())) {
                return VoteNextAction.ORGANIZER_CHOOSE_OPTION;
            }
            return VoteNextAction.REOPEN_ONCE;
        }

        Map<ObjectId, Integer> counts = new HashMap<>();
        for (VoteBallot ballot : ballots) {
            counts.put(ballot.getOptionId(), counts.getOrDefault(ballot.getOptionId(), 0) + 1);
        }
        int highestCount = 0;
        int leadingOptions = 0;
        for (int count : counts.values()) {
            if (count > highestCount) {
                highestCount = count;
                leadingOptions = 1;
            } else if (count == highestCount) {
                leadingOptions++;
            }
        }
        if (leadingOptions == 1) {
            return VoteNextAction.CONFIRM_TOP_OPTION;
        }
        if (Boolean.TRUE.equals(root.getTieBreakUsed())) {
            return VoteNextAction.ORGANIZER_CHOOSE_TIED_OPTION;
        }
        // Chờ lifecycle tạo vòng phụ. GET không ghi DB và không cho chọn trực tiếp để bỏ qua hòa lần đầu.
        return VoteNextAction.AWAITING_RESOLUTION;
    }
}
