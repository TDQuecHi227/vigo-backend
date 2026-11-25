package com.vigo_be.modules.interaction.model;

import java.time.Instant;
import java.util.List;

import com.vigo_be.modules.interaction.model.embedded.VoteBallot;
import com.vigo_be.modules.interaction.model.embedded.VoteOption;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@NoArgsConstructor
@Document(collection = "votes")
@CompoundIndex(
        name = "pending_vote_unique",
        def = "{'tripId': 1, 'itemId': 1}",
        partialFilter = "{'resolutionState': 'PENDING'}",
        unique = true
)
public class Vote {

    @Id
    private ObjectId id;

    private ObjectId tripId;
    private ObjectId itemId;
    private ObjectId createdByUserId;

    // Version được kiểm tra trong điều kiện cập nhật của repository ở các đợt sau.
    // Để null với document cũ nhằm phát hiện dữ liệu chưa migration, không tự coi là version 1.
    private Long version;
    private VoteStatus status;
    private ResolutionState resolutionState;
    private CloseReason closeReason;
    // Remember the original close decision; later membership changes must not enable cancel.
    private Boolean closedWithoutBallots;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;

    // Vòng đầu có rootVoteId = id và roundNumber = 1. Vòng phụ dùng cùng rootVoteId.
    private ObjectId rootVoteId;
    private ObjectId parentVoteId;
    private Integer roundNumber;
    private Long runoffDurationSeconds;
    private ObjectId selectedOptionId;

    // Các field dưới đây được quản lý ở root để không reset lượt khi chuyển vòng.
    private Boolean tieBreakUsed;
    private Boolean noBallotRetryUsed;
    private ObjectId activeVoteId;
    private Boolean currentCycle;
    private ObjectId previousRootVoteId;
    // Giữ dấu cần chốt lại kể cả lúc có chu kỳ chọn lại đang chạy rồi bị hủy.
    private Boolean reconfirmationRequired;
    private List<VoteOption> options;
    private List<VoteBallot> ballots;

    public enum VoteStatus {
        OPEN,
        CLOSED
    }

    public enum ResolutionState {
        PENDING,
        CONFIRMED,
        SUPERSEDED,
        CANCELLED
    }

    public enum CloseReason {
        MANUAL,
        DEADLINE
    }
}
