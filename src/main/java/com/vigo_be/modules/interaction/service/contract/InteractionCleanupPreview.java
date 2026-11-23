package com.vigo_be.modules.interaction.service.contract;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class InteractionCleanupPreview {

    private final long voteCount;
    private final long commentCount;
}
