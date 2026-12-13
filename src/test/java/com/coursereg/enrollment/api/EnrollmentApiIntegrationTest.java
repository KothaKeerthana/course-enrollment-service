package com.coursereg.enrollment.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.repository.LearnerRepository;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = ClassMode.AFTER_EACH_TEST_METHOD)
class EnrollmentApiIntegrationTest {

    private static final String BASE = "/api/offerings/CS201";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private LearnerRepository learners;

    private ResultActions enroll(String learnerId) throws Exception {
        return mvc.perform(post(BASE + "/enrollments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"learnerId\":\"" + learnerId + "\"}"));
    }

    private ResultActions drop(String learnerId) throws Exception {
        return mvc.perform(delete(BASE + "/enrollments/" + learnerId));
    }

    private ResultActions snapshot() throws Exception {
        return mvc.perform(get(BASE));
    }

    private void fill() throws Exception {
        enroll("alice").andExpect(status().isCreated());
        enroll("bob").andExpect(status().isCreated());
    }

    private static void problem(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void freshOffering() throws Exception {
        snapshot().andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value("CS201"))
                .andExpect(jsonPath("$.title").value("Data Structures"))
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.prerequisiteCourseId").value("CS101"))
                .andExpect(jsonPath("$.enrolledCount").value(0))
                .andExpect(jsonPath("$.seatsAvailable").value(2))
                .andExpect(jsonPath("$.enrolledLearnerIds").isEmpty())
                .andExpect(jsonPath("$.waitlistedLearnerIds").isEmpty());
    }

    @Test
    void enrollThenFillThenWaitlist() throws Exception {
        enroll("alice").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.waitlistPosition").doesNotExist());
        enroll("bob").andExpect(status().isCreated());
        enroll("carol").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));
        enroll("dave").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.waitlistPosition").value(2));
        snapshot().andExpect(jsonPath("$.enrolledCount").value(2))
                .andExpect(jsonPath("$.seatsAvailable").value(0))
                .andExpect(jsonPath("$.enrolledLearnerIds[0]").value("alice"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("bob"))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("carol"))
                .andExpect(jsonPath("$.waitlistedLearnerIds[1]").value("dave"));
    }

    @Test
    void duplicateEnrolled() throws Exception {
        enroll("alice").andExpect(status().isCreated());
        enroll("alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_ENROLLED"));
        snapshot().andExpect(jsonPath("$.enrolledCount").value(1))
                .andExpect(jsonPath("$.enrolledLearnerIds.length()").value(1));
    }

    @Test
    void duplicateWaitlistedKeepsPosition() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        enroll("dave").andExpect(status().isAccepted()).andExpect(jsonPath("$.waitlistPosition").value(2));
        enroll("carol").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));
        enroll("dave").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(2));
        snapshot().andExpect(jsonPath("$.waitlistedLearnerIds.length()").value(2))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("carol"));
    }

    @Test
    void ineligibleWithFreeSeats() throws Exception {
        problem(enroll("erin"), 422, "PREREQUISITE_NOT_MET");
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds").isEmpty())
                .andExpect(jsonPath("$.waitlistedLearnerIds").isEmpty())
                .andExpect(jsonPath("$.seatsAvailable").value(2));
    }

    @Test
    void ineligibleWhenFull() throws Exception {
        fill();
        problem(enroll("erin"), 422, "PREREQUISITE_NOT_MET");
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds.length()").value(2))
                .andExpect(jsonPath("$.enrolledLearnerIds[?(@ == 'erin')]").isEmpty())
                .andExpect(jsonPath("$.waitlistedLearnerIds").isEmpty());
    }

    @Test
    void unknownLearner() throws Exception {
        problem(enroll("zed"), 404, "LEARNER_NOT_FOUND");
    }

    @Test
    void unknownOffering() throws Exception {
        problem(mvc.perform(post("/api/offerings/NOPE/enrollments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"learnerId\":\"alice\"}")), 404, "OFFERING_NOT_FOUND");
        problem(mvc.perform(delete("/api/offerings/NOPE/enrollments/alice")), 404, "OFFERING_NOT_FOUND");
        problem(mvc.perform(get("/api/offerings/NOPE")), 404, "OFFERING_NOT_FOUND");
    }

    @Test
    void unknownPath() throws Exception {
        problem(mvc.perform(get("/api/nope")), 404, "NOT_FOUND");
    }

    @Test
    void dropEnrolledPromotesEarliestWaitlisted() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        enroll("dave").andExpect(status().isAccepted());
        drop("alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DROPPED"))
                .andExpect(jsonPath("$.learnerId").value("alice"))
                .andExpect(jsonPath("$.promotedLearnerId").value("carol"))
                .andExpect(jsonPath("$.removedIneligibleLearnerIds").isEmpty());
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds[0]").value("bob"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("carol"))
                .andExpect(jsonPath("$.enrolledCount").value(2))
                .andExpect(jsonPath("$.waitlistedLearnerIds.length()").value(1))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("dave"));
    }

    @Test
    void dropWithEmptyWaitlistFreesSeat() throws Exception {
        fill();
        drop("alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DROPPED"))
                .andExpect(jsonPath("$.promotedLearnerId").doesNotExist());
        snapshot().andExpect(jsonPath("$.seatsAvailable").value(1));
    }

    @Test
    void repeatedDropIs409AndNoSecondPromotion() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        enroll("dave").andExpect(status().isAccepted());
        drop("alice").andExpect(status().isOk());
        problem(drop("alice"), 409, "NOT_REGISTERED");
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds.length()").value(2))
                .andExpect(jsonPath("$.enrolledLearnerIds[0]").value("bob"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("carol"))
                .andExpect(jsonPath("$.waitlistedLearnerIds.length()").value(1))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("dave"));
    }

    @Test
    void dropWaitlistedLearner() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        enroll("dave").andExpect(status().isAccepted());
        drop("carol").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMOVED_FROM_WAITLIST"))
                .andExpect(jsonPath("$.promotedLearnerId").doesNotExist());
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds.length()").value(2))
                .andExpect(jsonPath("$.enrolledLearnerIds[0]").value("alice"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("bob"))
                .andExpect(jsonPath("$.waitlistedLearnerIds.length()").value(1))
                .andExpect(jsonPath("$.waitlistedLearnerIds[0]").value("dave"));
        enroll("dave").andExpect(status().isOk()).andExpect(jsonPath("$.waitlistPosition").value(1));
    }

    @Test
    void dropNeverRegistered() throws Exception {
        problem(drop("dave"), 409, "NOT_REGISTERED");
        snapshot().andExpect(jsonPath("$.seatsAvailable").value(2));
    }

    @Test
    void dropWithBlankPathLearnerId() throws Exception {
        // "%20" in the URI template is passed through as an already-encoded path segment: decoded to " ".
        problem(mvc.perform(delete(BASE + "/enrollments/{id}", " ")), 400, "INVALID_REQUEST");
        problem(mvc.perform(delete(java.net.URI.create(BASE + "/enrollments/%20"))), 400, "INVALID_REQUEST");
    }

    @Test
    void promotionSkipsLearnerWhoLostPrerequisite() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        enroll("dave").andExpect(status().isAccepted());
        // carol loses the prerequisite while waitlisted
        learners.save(new Learner("carol", Set.of()));
        drop("alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DROPPED"))
                .andExpect(jsonPath("$.promotedLearnerId").value("dave"))
                .andExpect(jsonPath("$.removedIneligibleLearnerIds.length()").value(1))
                .andExpect(jsonPath("$.removedIneligibleLearnerIds[0]").value("carol"));
        snapshot().andExpect(jsonPath("$.enrolledLearnerIds[0]").value("bob"))
                .andExpect(jsonPath("$.enrolledLearnerIds[1]").value("dave"))
                .andExpect(jsonPath("$.waitlistedLearnerIds").isEmpty())
                .andExpect(jsonPath("$.seatsAvailable").value(0));
    }

    @Test
    void promotionWithNoEligibleLeavesSeatOpen() throws Exception {
        fill();
        enroll("carol").andExpect(status().isAccepted());
        learners.save(new Learner("carol", Set.of()));
        drop("alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedLearnerId").doesNotExist())
                .andExpect(jsonPath("$.removedIneligibleLearnerIds[0]").value("carol"));
        snapshot().andExpect(jsonPath("$.waitlistedLearnerIds").isEmpty())
                .andExpect(jsonPath("$.seatsAvailable").value(1));
    }
}
