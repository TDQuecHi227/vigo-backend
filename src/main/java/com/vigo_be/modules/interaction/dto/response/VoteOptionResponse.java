package com.vigo_be.modules.interaction.dto.response;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VoteOptionResponse {

    private String id;
    private String placeId;
    private int voteCount;
}
