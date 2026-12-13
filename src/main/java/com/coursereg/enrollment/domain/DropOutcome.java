package com.coursereg.enrollment.domain;

import java.util.List;

/**
 * Result of a drop request. {@code promotedLearnerId} is null when nobody was promoted;
 * {@code removedIneligibleLearnerIds} lists waitlisted learners discarded by the promotion scan.
 */
public record DropOutcome(String offeringId, String learnerId, DropStatus status,
                          String promotedLearnerId, List<String> removedIneligibleLearnerIds, String message) {
}
