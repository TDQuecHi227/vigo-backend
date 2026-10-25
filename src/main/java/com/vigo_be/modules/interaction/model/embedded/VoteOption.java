package com.vigo_be.modules.interaction.model.embedded;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;

@Getter
@Setter
@NoArgsConstructor
public class VoteOption {

    @Id
    private ObjectId id;

    private ObjectId placeId;
}
