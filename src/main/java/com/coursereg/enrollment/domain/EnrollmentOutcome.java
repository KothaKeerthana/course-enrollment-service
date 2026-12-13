package com.coursereg.enrollment.domain;

/** Result of an enroll request. {@code waitlistPosition} is 1-based and only set for waitlist statuses. */
public record EnrollmentOutcome(String offeringId, String learnerId, EnrollmentStatus status,
                                Integer waitlistPosition, String message) {
}
