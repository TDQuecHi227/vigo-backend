package com.vigo_be.modules.template.service;

import java.util.List;

import com.vigo_be.modules.itinerary.service.ItinerarySchedule;
import com.vigo_be.modules.place.repository.PlaceRepository;
import com.vigo_be.modules.template.repository.ItineraryTemplateRepository;
import com.vigo_be.modules.template.dto.request.SaveItineraryTemplateRequest;
import com.vigo_be.modules.trip.repository.TripRepository;
import com.vigo_be.modules.trip.service.TripMapper;
import com.vigo_be.modules.trip.service.TripService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ItineraryTemplateServiceTest {

    @Mock private ItineraryTemplateRepository templates;
    @Mock private TripService trips;
    @Mock private TripRepository tripRepository;
    @Mock private TripMapper tripMapper;
    @Mock private ItinerarySchedule schedule;
    @Mock private PlaceRepository places;
    @InjectMocks private ItineraryTemplateService service;

    @Test
    void rejectsRecommendationSizeOutsideOneToFifty() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.recommend("Da Nang", 3, BigDecimal.valueOf(2_000_000), 0));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(templates, trips, tripRepository, tripMapper, schedule, places);
    }

    @Test
    void rejectsInvalidDurationAndNegativeBudgetBeforeLoadingTemplates() {
        assertThrows(ResponseStatusException.class,
                () -> service.recommend("Da Nang", 61, BigDecimal.ZERO, 10));
        assertThrows(ResponseStatusException.class,
                () -> service.recommend("Da Nang", 2, BigDecimal.valueOf(-1), 10));
        verifyNoInteractions(templates, trips, tripRepository, tripMapper, schedule, places);
    }

    @Test
    void rejectsFractionalTemplateBudgetBeforeLoadingPlacesOrSaving() {
        SaveItineraryTemplateRequest request = new SaveItineraryTemplateRequest(
                "Weekend trip", null, "Da Nang", 1, new BigDecimal("1.5"), List.of(),
                List.of(new SaveItineraryTemplateRequest.TemplateDayRequest(1, List.of())));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.create("64b000000000000000000051", request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(templates, trips, tripRepository, tripMapper, schedule, places);
    }
}
