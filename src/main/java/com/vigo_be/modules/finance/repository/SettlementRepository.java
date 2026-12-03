package com.vigo_be.modules.finance.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.finance.model.Settlement;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SettlementRepository extends MongoRepository<Settlement, ObjectId> {

    List<Settlement> findByTripIdOrderByCreateAtDesc(ObjectId tripId);

    Optional<Settlement> findByIdAndTripId(ObjectId id, ObjectId tripId);

    boolean existsByTripIdAndFromMemberIdAndToMemberIdAndAmountAndStatus(ObjectId tripId, ObjectId fromMemberId,
            ObjectId toMemberId, BigDecimal amount, Settlement.SettlementStatus status);
}
