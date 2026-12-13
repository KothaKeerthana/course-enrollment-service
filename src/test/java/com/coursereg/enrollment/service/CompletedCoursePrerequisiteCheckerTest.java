package com.coursereg.enrollment.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.repository.InMemoryLearnerRepository;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CompletedCoursePrerequisiteCheckerTest {

    private final InMemoryLearnerRepository learners = new InMemoryLearnerRepository();
    private final CompletedCoursePrerequisiteChecker checker = new CompletedCoursePrerequisiteChecker(learners);

    @Test
    void nullPrerequisiteIsAlwaysEligibleEvenForLearnerWithNoCourses() {
        learners.save(new Learner("a", Set.of()));
        assertThat(checker.isEligible("a", null)).isTrue();
    }

    @Test
    void nullPrerequisiteIsEligibleEvenForUnknownLearner() {
        assertThat(checker.isEligible("ghost", null)).isTrue();
    }

    @Test
    void eligibleOnlyWhenPrerequisiteCompleted() {
        learners.save(new Learner("a", Set.of("CS101", "MA100")));
        learners.save(new Learner("b", Set.of("MA100")));
        assertThat(checker.isEligible("a", "CS101")).isTrue();
        assertThat(checker.isEligible("b", "CS101")).isFalse();
    }

    @Test
    void unknownLearnerIsNotEligibleForARealPrerequisite() {
        assertThat(checker.isEligible("ghost", "CS101")).isFalse();
    }

    @Test
    void nullCompletedCoursesTreatedAsEmpty() {
        learners.save(new Learner("a", null));
        assertThat(checker.isEligible("a", "CS101")).isFalse();
    }
}
