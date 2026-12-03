package com.vigo_be.modules.template.repository;

import java.util.List;

import com.vigo_be.modules.template.model.ItineraryTemplate;
import com.vigo_be.modules.template.model.ItineraryTemplate.TemplateStatus;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Standard Spring Data repository for administrator-managed templates. */
public interface ItineraryTemplateRepository extends MongoRepository<ItineraryTemplate, ObjectId> {

    List<ItineraryTemplate> findByStatusOrderByPublishedAtDesc(TemplateStatus status);

    List<ItineraryTemplate> findByStatusOrderByUpdatedAtDesc(TemplateStatus status);

}
