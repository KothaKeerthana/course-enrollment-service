package com.coursereg.enrollment.domain;

import java.util.Set;

public record Learner(String id, Set<String> completedCourseIds) {

    public Learner {
        completedCourseIds = completedCourseIds == null ? Set.of() : Set.copyOf(completedCourseIds);
    }
}
