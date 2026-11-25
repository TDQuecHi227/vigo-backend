package com.vigo_be.modules.interaction.dto.response;

// Là dữ liệu server suy ra để frontend hiển thị, không lưu vào document Vote.
public enum VoteNextAction {
    VOTING,
    // Vote đã hết hạn/đóng nhưng chưa được xử lý kết quả. Không tiếp tục hiển thị VOTING.
    AWAITING_RESOLUTION,
    CONFIRM_TOP_OPTION,
    FOLLOW_RUNOFF,
    ORGANIZER_CHOOSE_TIED_OPTION,
    REOPEN_ONCE,
    ORGANIZER_CHOOSE_OPTION,
    ORGANIZER_CHOOSE_OR_CANCEL,
    NONE
}
