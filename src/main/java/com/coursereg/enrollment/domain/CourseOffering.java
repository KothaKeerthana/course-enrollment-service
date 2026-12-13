package com.coursereg.enrollment.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Mutable aggregate holding capacity, enrolled learners and the FIFO waitlist.
 * Not thread-safe; callers must serialize access per offering.
 */
public class CourseOffering {

    private final String id;
    private final String title;
    private final int capacity;
    private final String prerequisiteCourseId;
    private final Set<String> enrolled = new LinkedHashSet<>();
    private final Set<String> waitlist = new LinkedHashSet<>();

    public CourseOffering(String id, String title, int capacity, String prerequisiteCourseId) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Offering id must not be blank");
        }
        if (capacity < 0) {
            throw new IllegalArgumentException("Capacity must not be negative");
        }
        this.id = id;
        this.title = title;
        this.capacity = capacity;
        this.prerequisiteCourseId = prerequisiteCourseId;
    }

    public String id() {
        return id;
    }

    public String prerequisiteCourseId() {
        return prerequisiteCourseId;
    }

    public boolean isEnrolled(String learnerId) {
        return enrolled.contains(learnerId);
    }

    public boolean isWaitlisted(String learnerId) {
        return waitlist.contains(learnerId);
    }

    public boolean hasOpenSeat() {
        return enrolled.size() < capacity;
    }

    public void enroll(String learnerId) {
        if (!hasOpenSeat()) {
            throw new IllegalStateException("Offering " + id + " is full");
        }
        enrolled.add(learnerId);
    }

    public void addToWaitlist(String learnerId) {
        waitlist.add(learnerId);
    }

    public void removeEnrolled(String learnerId) {
        enrolled.remove(learnerId);
    }

    public void removeFromWaitlist(String learnerId) {
        waitlist.remove(learnerId);
    }

    /** Returns the 1-based waitlist position of the learner, or 0 if not waitlisted. */
    public int waitlistPositionOf(String learnerId) {
        return new ArrayList<>(waitlist).indexOf(learnerId) + 1;
    }

    /** Returns a copy of the waitlist in arrival order. */
    public List<String> waitlistedLearnerIds() {
        return List.copyOf(waitlist);
    }

    public OfferingSnapshot snapshot() {
        return new OfferingSnapshot(id, title, capacity, prerequisiteCourseId,
                enrolled.size(), capacity - enrolled.size(),
                List.copyOf(enrolled), List.copyOf(waitlist));
    }
}
