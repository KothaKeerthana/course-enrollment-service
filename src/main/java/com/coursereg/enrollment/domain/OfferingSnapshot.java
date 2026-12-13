package com.coursereg.enrollment.domain;

import java.util.List;

/** Immutable read view of a {@link CourseOffering}. */
public record OfferingSnapshot(String offeringId, String title, int capacity, String prerequisiteCourseId,
                               int enrolledCount, int seatsAvailable,
                               List<String> enrolledLearnerIds, List<String> waitlistedLearnerIds) {
}
