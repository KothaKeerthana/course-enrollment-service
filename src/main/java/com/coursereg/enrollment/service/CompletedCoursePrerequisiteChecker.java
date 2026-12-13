package com.coursereg.enrollment.service;

import com.coursereg.enrollment.repository.LearnerRepository;
import org.springframework.stereotype.Component;

/** Eligible when there is no prerequisite or the learner has completed it. Unknown learners are not eligible. */
@Component
public class CompletedCoursePrerequisiteChecker implements PrerequisiteChecker {

    private final LearnerRepository learners;

    public CompletedCoursePrerequisiteChecker(LearnerRepository learners) {
        this.learners = learners;
    }

    @Override
    public boolean isEligible(String learnerId, String prerequisiteCourseId) {
        if (prerequisiteCourseId == null) {
            return true;
        }
        return learners.findById(learnerId)
                .map(learner -> learner.completedCourseIds().contains(prerequisiteCourseId))
                .orElse(false);
    }
}
