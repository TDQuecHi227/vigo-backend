package com.vigo_be.modules.trip.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;

import com.vigo_be.modules.trip.dto.request.CreateTripRequest;
import com.vigo_be.modules.trip.dto.request.UpdateTripRequest;
import com.vigo_be.modules.trip.dto.response.TripMemberResponse;
import com.vigo_be.modules.trip.dto.response.TripResponse;
import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.service.TripMemberService;
import com.vigo_be.modules.trip.service.TripService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest({TripController.class, TripMemberController.class})
@WithMockUser(username = TripControllerTest.USER_ID)
class TripControllerTest {

    static final String USER_ID = "64b000000000000000000001";
    private static final String TRIP_ID = "64b000000000000000000002";
    private static final String MEMBER_ID = "64b000000000000000000003";
    private static final String TRIP_PATH = "/trips/" + TRIP_ID;
    private static final String CREATE_BODY = """
            {"name":"Beach trip","destination":"Da Nang",
             "startDate":"2026-11-01T00:00:00Z","endDate":"2026-11-05T00:00:00Z",
             "estimatedBudget":1000000}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private TripMemberService memberService;

    @Test
    void createReturns201AndLocationWithApiContextAndUsesAuthenticatedUser() throws Exception {
        when(tripService.createTrip(eq(USER_ID), any(CreateTripRequest.class))).thenReturn(tripResponse());

        mvc.perform(post("/api/trips").contextPath("/api").with(csrf())
                        .param("currentUserId", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/trips/" + TRIP_ID))
                .andExpect(jsonPath("$.id").value(TRIP_ID));

        verify(tripService).createTrip(eq(USER_ID), any(CreateTripRequest.class));
    }

    @Test
    void createRejectsMissingRequiredFields() throws Exception {
        mvc.perform(post("/trips").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(tripService);
    }

    @Test
    void createRejectsReversedDates() throws Exception {
        mvc.perform(post("/trips").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_BODY.replace("2026-11-05", "2026-10-30")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(tripService);
    }

    @Test
    void listUsesDefaultSortAndStablePageMetadata() throws Exception {
        when(tripService.getTrips(eq(USER_ID), any(Pageable.class))).thenAnswer(call ->
                new PageImpl<>(List.of(tripResponse()), call.getArgument(1), 1));

        mvc.perform(get("/trips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(TRIP_ID))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.size").value(20));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(tripService).getTrips(eq(USER_ID), captor.capture());
        assertEquals(Sort.by(Sort.Direction.DESC, "updatedAt"), captor.getValue().getSort());
    }

    @Test
    void listAcceptsPageSizeAndSortParameters() throws Exception {
        when(tripService.getTrips(eq(USER_ID), any(Pageable.class))).thenAnswer(call ->
                new PageImpl<>(List.of(), call.getArgument(1), 0));
        mvc.perform(get("/trips").param("page", "2").param("size", "5").param("sort", "name,asc"))
                .andExpect(status().isOk());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(tripService).getTrips(eq(USER_ID), captor.capture());
        assertEquals(2, captor.getValue().getPageNumber());
        assertEquals(5, captor.getValue().getPageSize());
        assertEquals(Sort.by("name"), captor.getValue().getSort());
    }

    @Test
    void getReturnsTrip() throws Exception {
        when(tripService.getTripById(TRIP_ID, USER_ID)).thenReturn(tripResponse());
        mvc.perform(get(TRIP_PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(TRIP_ID));
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mvc.perform(get("/trips").with(anonymous()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(tripService);
    }

    @Test
    void principalWithoutMongoUserIdIsRejected() throws Exception {
        mvc.perform(get("/trips").with(user("email@example.com"))).andExpect(status().isUnauthorized());
        verifyNoInteractions(tripService);
    }

    @Test
    void serviceForbiddenStatusIsPreserved() throws Exception {
        when(tripService.getTripById(TRIP_ID, USER_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a member"));
        mvc.perform(get(TRIP_PATH)).andExpect(status().isForbidden());
    }

    @Test
    void serviceNotFoundStatusIsPreserved() throws Exception {
        when(tripService.getTripById(TRIP_ID, USER_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        mvc.perform(get(TRIP_PATH)).andExpect(status().isNotFound());
    }

    @Test
    void patchAcceptsPartialUpdate() throws Exception {
        when(tripService.updateTrip(eq(TRIP_ID), eq(USER_ID), any(UpdateTripRequest.class)))
                .thenReturn(tripResponse());
        mvc.perform(patch(TRIP_PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<UpdateTripRequest> captor = ArgumentCaptor.forClass(UpdateTripRequest.class);
        verify(tripService).updateTrip(eq(TRIP_ID), eq(USER_ID), captor.capture());
        assertEquals("Updated", captor.getValue().getName());
    }

    @Test
    void patchRejectsBlankNameAndNegativeBudget() throws Exception {
        mvc.perform(patch(TRIP_PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"estimatedBudget\":-1}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(tripService);
    }

    @Test
    void deleteReturns204WithNoBody() throws Exception {
        mvc.perform(delete(TRIP_PATH).with(csrf()))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        verify(tripService).deleteTrip(TRIP_ID, USER_ID);
    }

    @Test
    void listMembersReturnsResponses() throws Exception {
        TripMemberResponse member = new TripMemberResponse();
        member.setUserId(MEMBER_ID);
        when(memberService.getTripMembers(TRIP_ID, USER_ID)).thenReturn(List.of(member));
        mvc.perform(get(TRIP_PATH + "/members"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].userId").value(MEMBER_ID));
    }

    @Test
    void patchMemberRoleBindsEnumAndAuthenticatedActor() throws Exception {
        mvc.perform(patch(TRIP_PATH + "/members/" + MEMBER_ID + "/role").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isOk());
        verify(memberService).updateMemberRole(TRIP_ID, USER_ID, MEMBER_ID, TripRole.VIEWER);
    }

    @Test
    void missingMemberRoleIsRejected() throws Exception {
        mvc.perform(patch(TRIP_PATH + "/members/" + MEMBER_ID + "/role").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(memberService);
    }

    @Test
    void unknownMemberRoleIsRejected() throws Exception {
        mvc.perform(patch(TRIP_PATH + "/members/" + MEMBER_ID + "/role").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(memberService);
    }

    @Test
    void deleteMemberReturns204() throws Exception {
        mvc.perform(delete(TRIP_PATH + "/members/" + MEMBER_ID).with(csrf()))
                .andExpect(status().isNoContent());
        verify(memberService).removeMember(TRIP_ID, USER_ID, MEMBER_ID);
    }

    @Test
    void deleteMeUsesLeaveOperationInsteadOfRemoveMember() throws Exception {
        mvc.perform(delete(TRIP_PATH + "/members/me").with(csrf()))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        verify(memberService).leaveTrip(TRIP_ID, USER_ID);
        verify(memberService, never()).removeMember(anyString(), anyString(), anyString());
    }

    private TripResponse tripResponse() {
        TripResponse response = new TripResponse();
        response.setId(TRIP_ID);
        response.setName("Beach trip");
        return response;
    }
}
