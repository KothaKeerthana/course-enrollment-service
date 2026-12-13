package com.coursereg.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.repository.LearnerRepository;
import com.coursereg.enrollment.service.CourseEnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CourseEnrollmentApplicationTests {

    @Autowired
    private CourseEnrollmentService service;

    @Autowired
    private LearnerRepository learners;

    @Test
    void contextLoadsAndOfferingIsSeeded() {
        OfferingSnapshot s = service.getOffering("CS201");
        assertThat(s.offeringId()).isEqualTo("CS201");
        assertThat(s.title()).isEqualTo("Data Structures");
        assertThat(s.capacity()).isEqualTo(2);
        assertThat(s.prerequisiteCourseId()).isEqualTo("CS101");
        assertThat(s.enrolledCount()).isZero();
        assertThat(s.seatsAvailable()).isEqualTo(2);
        assertThat(s.enrolledLearnerIds()).isEmpty();
        assertThat(s.waitlistedLearnerIds()).isEmpty();
    }

    @Test
    void learnersAreSeeded() {
        for (String id : new String[] {"alice", "bob", "carol", "dave"}) {
            assertThat(learners.findById(id)).get().extracting(Learner::completedCourseIds)
                    .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.COLLECTION)
                    .containsExactly("CS101");
        }
        assertThat(learners.findById("erin")).get().extracting(Learner::completedCourseIds)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.COLLECTION).isEmpty();
        assertThat(learners.findById("nobody")).isEmpty();
    }
}
