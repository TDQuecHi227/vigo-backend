package com.vigo_be.modules.moderation.repository;

import com.vigo_be.modules.moderation.model.Report;
import com.vigo_be.modules.moderation.model.Report.ReportStatus;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ReportRepository extends MongoRepository<Report, ObjectId> {
    Optional<Report> findByReporterIdAndTargetTypeAndTargetId(
            ObjectId reporterId,
            Report.ReportTargetType targetType,
            ObjectId targetId);

    Page<Report> findByStatusOrderByCreatedAtAsc(ReportStatus status, Pageable pageable);

    Page<Report> findAllByOrderByCreatedAtAsc(Pageable pageable);
}
