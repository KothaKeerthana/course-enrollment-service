package com.coursereg.enrollment.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coursereg.enrollment.domain.DropOutcome;
import com.coursereg.enrollment.domain.DropStatus;
import com.coursereg.enrollment.domain.EnrollmentOutcome;
import com.coursereg.enrollment.domain.EnrollmentStatus;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.service.CourseEnrollmentService;
import com.coursereg.enrollment.service.InvalidRequestException;
import com.coursereg.enrollment.service.LearnerNotFoundException;
import com.coursereg.enrollment.service.OfferingNotFoundException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(EnrollmentController.class)
class EnrollmentControllerTest {

    private static final String ENROLL = "/api/offerings/CS201/enrollments";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CourseEnrollmentService service;

    private ResultActions postEnroll(String body) throws Exception {
        return mvc.perform(post(ENROLL).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static EnrollmentOutcome outcome(EnrollmentStatus s, Integer pos) {
        return new EnrollmentOutcome("CS201", "alice", s, pos, "msg");
    }

    private static void assertProblem(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.code").value(code));
    }

    // ---- enroll status mapping ----

    @Test
    void enrolledIs201WithFieldNames() throws Exception {
        when(service.enroll("CS201", "alice")).thenReturn(outcome(EnrollmentStatus.ENROLLED, null));
        postEnroll("{\"learnerId\":\"alice\"}")
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.offeringId").value("CS201"))
                .andExpect(jsonPath("$.learnerId").value("alice"))
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.waitlistPosition").doesNotExist())
                .andExpect(jsonPath("$.message").value("msg"));
    }

    @Test
    void waitlistedIs202WithPosition() throws Exception {
        when(service.enroll("CS201", "alice")).thenReturn(outcome(EnrollmentStatus.WAITLISTED, 3));
        postEnroll("{\"learnerId\":\"alice\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(3));
    }

    @Test
    void alreadyEnrolledIs200() throws Exception {
        when(service.enroll("CS201", "alice")).thenReturn(outcome(EnrollmentStatus.ALREADY_ENROLLED, null));
        postEnroll("{\"learnerId\":\"alice\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_ENROLLED"));
    }

    @Test
    void alreadyWaitlistedIs200WithPosition() throws Exception {
        when(service.enroll("CS201", "alice")).thenReturn(outcome(EnrollmentStatus.ALREADY_WAITLISTED, 2));
        postEnroll("{\"learnerId\":\"alice\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(2));
    }

    @Test
    void notEligibleIs422ProblemWithCode() throws Exception {
        when(service.enroll("CS201", "alice")).thenReturn(outcome(EnrollmentStatus.NOT_ELIGIBLE, null));
        assertProblem(postEnroll("{\"learnerId\":\"alice\"}"), 422, "PREREQUISITE_NOT_MET");
    }

    @Test
    void everyEnrollmentStatusIsMapped() throws Exception {
        for (EnrollmentStatus s : EnrollmentStatus.values()) {
            when(service.enroll("CS201", "alice")).thenReturn(outcome(s, null));
            int expected = switch (s) {
                case ENROLLED -> 201;
                case WAITLISTED -> 202;
                case ALREADY_ENROLLED, ALREADY_WAITLISTED -> 200;
                case NOT_ELIGIBLE -> 422;
            };
            postEnroll("{\"learnerId\":\"alice\"}").andExpect(status().is(expected));
        }
    }

    // ---- drop status mapping ----

    @Test
    void droppedIs200WithAllFields() throws Exception {
        when(service.drop("CS201", "alice")).thenReturn(
                new DropOutcome("CS201", "alice", DropStatus.DROPPED, "bob", List.of("carol", "dave"), "m"));
        mvc.perform(delete(ENROLL + "/alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value("CS201"))
                .andExpect(jsonPath("$.learnerId").value("alice"))
                .andExpect(jsonPath("$.status").value("DROPPED"))
                .andExpect(jsonPath("$.promotedLearnerId").value("bob"))
                .andExpect(jsonPath("$.removedIneligibleLearnerIds[0]").value("carol"))
                .andExpect(jsonPath("$.removedIneligibleLearnerIds[1]").value("dave"))
                .andExpect(jsonPath("$.message").value("m"));
    }

    @Test
    void droppedWithoutPromotionHasNullPromotedAndEmptyRemovedList() throws Exception {
        when(service.drop("CS201", "alice")).thenReturn(
                new DropOutcome("CS201", "alice", DropStatus.DROPPED, null, List.of(), "m"));
        mvc.perform(delete(ENROLL + "/alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedLearnerId").doesNotExist())
                .andExpect(jsonPath("$.removedIneligibleLearnerIds").isArray())
                .andExpect(jsonPath("$.removedIneligibleLearnerIds").isEmpty());
    }

    @Test
    void removedFromWaitlistIs200() throws Exception {
        when(service.drop("CS201", "alice")).thenReturn(
                new DropOutcome("CS201", "alice", DropStatus.REMOVED_FROM_WAITLIST, null, List.of(), "m"));
        mvc.perform(delete(ENROLL + "/alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMOVED_FROM_WAITLIST"));
    }

    @Test
    void notRegisteredIs409ProblemWithCode() throws Exception {
        when(service.drop("CS201", "alice")).thenReturn(
                new DropOutcome("CS201", "alice", DropStatus.NOT_REGISTERED, null, List.of(), "m"));
        assertProblem(mvc.perform(delete(ENROLL + "/alice")), 409, "NOT_REGISTERED");
    }

    // ---- GET ----

    @Test
    void getReturnsSnapshotWithFieldNames() throws Exception {
        when(service.getOffering("CS201")).thenReturn(new OfferingSnapshot(
                "CS201", "Data Structures", 2, "CS101", 2, 0, List.of("alice", "bob"), List.of("carol")));
        mvc.perform(get("/api/offerings/CS201"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value("CS201"))
                .andExpect(jsonPath("$.title").value("Data Structures"))
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.prerequisiteCourseId").value("CS101"))
                .andExpect(jsonPath("$.enrolledCount").value(2))
                .andExpect(jsonPath("$.seatsAvailable").value(0))
                .andExpect(jsonPath("$.enrolledLearnerIds[0]").value("alice"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("bob"))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("carol"));
    }

    // ---- exceptions ----

    @Test
    void offeringNotFoundOnEnroll() throws Exception {
        when(service.enroll(anyString(), anyString())).thenThrow(new OfferingNotFoundException("X"));
        assertProblem(postEnroll("{\"learnerId\":\"alice\"}"), 404, "OFFERING_NOT_FOUND");
    }

    @Test
    void offeringNotFoundOnDrop() throws Exception {
        when(service.drop(anyString(), anyString())).thenThrow(new OfferingNotFoundException("X"));
        assertProblem(mvc.perform(delete(ENROLL + "/alice")), 404, "OFFERING_NOT_FOUND");
    }

    @Test
    void offeringNotFoundOnGet() throws Exception {
        when(service.getOffering(anyString())).thenThrow(new OfferingNotFoundException("X"));
        assertProblem(mvc.perform(get("/api/offerings/X")), 404, "OFFERING_NOT_FOUND");
    }

    @Test
    void learnerNotFoundOnEnroll() throws Exception {
        when(service.enroll(anyString(), anyString())).thenThrow(new LearnerNotFoundException("zed"));
        assertProblem(postEnroll("{\"learnerId\":\"zed\"}"), 404, "LEARNER_NOT_FOUND");
    }

    @Test
    void invalidRequestExceptionFromServiceIs400() throws Exception {
        when(service.drop(anyString(), anyString())).thenThrow(new InvalidRequestException("bad"));
        assertProblem(mvc.perform(delete(ENROLL + "/alice")), 400, "INVALID_REQUEST");
    }

    // ---- validation: service never called ----

    @Test
    void missingLearnerIdIs400() throws Exception {
        assertProblem(postEnroll("{}"), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    @Test
    void nullLearnerIdIs400() throws Exception {
        assertProblem(postEnroll("{\"learnerId\":null}"), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    @Test
    void emptyLearnerIdIs400() throws Exception {
        assertProblem(postEnroll("{\"learnerId\":\"\"}"), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    @Test
    void blankLearnerIdIs400() throws Exception {
        assertProblem(postEnroll("{\"learnerId\":\"   \"}"), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    @Test
    void emptyBodyIs400() throws Exception {
        assertProblem(mvc.perform(post(ENROLL).contentType(MediaType.APPLICATION_JSON)), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    @Test
    void malformedJsonIs400() throws Exception {
        assertProblem(postEnroll("{\"learnerId\": "), 400, "INVALID_REQUEST");
        verifyNoInteractions(service);
    }

    // ---- framework and unexpected errors ----

    @Test
    void wrongContentTypeIs415() throws Exception {
        assertProblem(mvc.perform(post(ENROLL).contentType(MediaType.TEXT_PLAIN).content("alice")),
                415, "UNSUPPORTED_MEDIA_TYPE");
        verifyNoInteractions(service);
    }

    @Test
    void missingContentTypeIs415() throws Exception {
        assertProblem(mvc.perform(post(ENROLL).content("{\"learnerId\":\"alice\"}")),
                415, "UNSUPPORTED_MEDIA_TYPE");
        verifyNoInteractions(service);
    }

    @Test
    void wrongHttpMethodIs405() throws Exception {
        assertProblem(mvc.perform(put(ENROLL).contentType(MediaType.APPLICATION_JSON).content("{}")),
                405, "METHOD_NOT_ALLOWED");
        verifyNoInteractions(service);
    }

    @Test
    void unexpectedExceptionIs500WithoutLeakingMessage() throws Exception {
        when(service.enroll(anyString(), anyString())).thenThrow(new RuntimeException("secret internal detail"));
        ResultActions result = postEnroll("{\"learnerId\":\"alice\"}");
        assertProblem(result, 500, "INTERNAL_ERROR");
        result.andExpect(content().string(not(containsString("secret internal detail"))));
    }

    @Test
    void validRequestPassesLearnerIdToService() throws Exception {
        when(service.enroll(anyString(), anyString())).thenReturn(outcome(EnrollmentStatus.ENROLLED, null));
        postEnroll("{\"learnerId\":\"alice\"}").andExpect(status().isCreated());
        verify(service).enroll("CS201", "alice");
        verify(service, never()).drop(any(), any());
    }
}
