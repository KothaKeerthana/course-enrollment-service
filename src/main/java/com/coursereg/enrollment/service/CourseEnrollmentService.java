package com.coursereg.enrollment.service;

import com.coursereg.enrollment.domain.CourseOffering;
import com.coursereg.enrollment.domain.DropOutcome;
import com.coursereg.enrollment.domain.DropStatus;
import com.coursereg.enrollment.domain.EnrollmentOutcome;
import com.coursereg.enrollment.domain.EnrollmentStatus;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.repository.CourseOfferingRepository;
import com.coursereg.enrollment.repository.LearnerRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;

/** Owns all state transitions. Every operation on an offering runs under that offering's lock. */
@Service
public class CourseEnrollmentService {

    private final CourseOfferingRepository offerings;
    private final LearnerRepository learners;
    private final PrerequisiteChecker prerequisiteChecker;
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public CourseEnrollmentService(CourseOfferingRepository offerings, LearnerRepository learners,
                                   PrerequisiteChecker prerequisiteChecker) {
        this.offerings = offerings;
        this.learners = learners;
        this.prerequisiteChecker = prerequisiteChecker;
    }

    public EnrollmentOutcome enroll(String offeringId, String learnerId) {
        requireNonBlank(offeringId, "Offering id");
        requireNonBlank(learnerId, "Learner id");
        CourseOffering offering = findOffering(offeringId);
        if (learners.findById(learnerId).isEmpty()) {
            throw new LearnerNotFoundException(learnerId);
        }
        ReentrantLock lock = lockFor(offeringId);
        lock.lock();
        try {
            if (offering.isEnrolled(learnerId)) {
                return enrollment(offeringId, learnerId, EnrollmentStatus.ALREADY_ENROLLED, null,
                        "Learner is already enrolled.");
            }
            if (offering.isWaitlisted(learnerId)) {
                int position = offering.waitlistPositionOf(learnerId);
                return enrollment(offeringId, learnerId, EnrollmentStatus.ALREADY_WAITLISTED, position,
                        "Learner is already on the waitlist at position " + position + ".");
            }
            if (!prerequisiteChecker.isEligible(learnerId, offering.prerequisiteCourseId())) {
                return enrollment(offeringId, learnerId, EnrollmentStatus.NOT_ELIGIBLE, null,
                        "Learner has not completed the prerequisite " + offering.prerequisiteCourseId() + ".");
            }
            if (offering.hasOpenSeat()) {
                offering.enroll(learnerId);
                offerings.save(offering);
                return enrollment(offeringId, learnerId, EnrollmentStatus.ENROLLED, null,
                        "Learner is enrolled.");
            }
            offering.addToWaitlist(learnerId);
            offerings.save(offering);
            int position = offering.waitlistPositionOf(learnerId);
            return enrollment(offeringId, learnerId, EnrollmentStatus.WAITLISTED, position,
                    "Offering is full; learner is on the waitlist at position " + position + ".");
        } finally {
            lock.unlock();
        }
    }

    public DropOutcome drop(String offeringId, String learnerId) {
        requireNonBlank(offeringId, "Offering id");
        requireNonBlank(learnerId, "Learner id");
        CourseOffering offering = findOffering(offeringId);
        ReentrantLock lock = lockFor(offeringId);
        lock.lock();
        try {
            if (offering.isEnrolled(learnerId)) {
                return dropEnrolled(offering, learnerId);
            }
            if (offering.isWaitlisted(learnerId)) {
                offering.removeFromWaitlist(learnerId);
                offerings.save(offering);
                return dropOutcome(offeringId, learnerId, DropStatus.REMOVED_FROM_WAITLIST, null, List.of(),
                        "Learner was removed from the waitlist.");
            }
            return dropOutcome(offeringId, learnerId, DropStatus.NOT_REGISTERED, null, List.of(),
                    "Learner is neither enrolled nor waitlisted.");
        } finally {
            lock.unlock();
        }
    }

    public OfferingSnapshot getOffering(String offeringId) {
        requireNonBlank(offeringId, "Offering id");
        CourseOffering offering = findOffering(offeringId);
        ReentrantLock lock = lockFor(offeringId);
        lock.lock();
        try {
            return offering.snapshot();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Scans the waitlist first, mutating only afterwards, so a failing prerequisite check
     * leaves the offering untouched.
     */
    private DropOutcome dropEnrolled(CourseOffering offering, String learnerId) {
        List<String> removed = new ArrayList<>();
        String promoted = null;
        for (String candidate : offering.waitlistedLearnerIds()) {
            if (prerequisiteChecker.isEligible(candidate, offering.prerequisiteCourseId())) {
                promoted = candidate;
                break;
            }
            removed.add(candidate);
        }

        offering.removeEnrolled(learnerId);
        removed.forEach(offering::removeFromWaitlist);
        if (promoted != null) {
            offering.removeFromWaitlist(promoted);
            offering.enroll(promoted);
        }
        offerings.save(offering);

        String message = promoted == null
                ? "Learner was dropped; the seat is open."
                : "Learner was dropped; " + promoted + " was promoted from the waitlist.";
        return dropOutcome(offering.id(), learnerId, DropStatus.DROPPED, promoted, List.copyOf(removed), message);
    }

    private CourseOffering findOffering(String offeringId) {
        return offerings.findById(offeringId).orElseThrow(() -> new OfferingNotFoundException(offeringId));
    }

    private ReentrantLock lockFor(String offeringId) {
        return locks.computeIfAbsent(offeringId, id -> new ReentrantLock());
    }

    private static void requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException(name + " must not be blank");
        }
    }

    private static EnrollmentOutcome enrollment(String offeringId, String learnerId, EnrollmentStatus status,
                                                Integer position, String message) {
        return new EnrollmentOutcome(offeringId, learnerId, status, position, message);
    }

    private static DropOutcome dropOutcome(String offeringId, String learnerId, DropStatus status,
                                           String promoted, List<String> removed, String message) {
        return new DropOutcome(offeringId, learnerId, status, promoted, removed, message);
    }
}
