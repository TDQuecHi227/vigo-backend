package com.vigo_be.modules.finance.repository;

import java.util.List;
import java.util.Optional;

import com.vigo_be.modules.finance.model.Expense;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ExpenseRepository extends MongoRepository<Expense, ObjectId> {

    List<Expense> findByTripIdOrderByCreatedAtDesc(ObjectId tripId);

    Optional<Expense> findByIdAndTripId(ObjectId id, ObjectId tripId);

    Optional<Expense> findFirstByTripIdAndItineraryItemId(ObjectId tripId, ObjectId itineraryItemId);
}
