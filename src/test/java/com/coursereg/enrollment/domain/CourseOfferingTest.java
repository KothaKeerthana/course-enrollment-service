package com.coursereg.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CourseOfferingTest {

    @Test
    void rejectsBlankIdAndNegativeCapacity() {
        assertThatThrownBy(() -> new CourseOffering(null, "t", 1, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CourseOffering(" ", "t", 1, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CourseOffering("id", "t", -1, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zeroCapacityIsAllowedAndHasNoOpenSeat() {
        CourseOffering o = new CourseOffering("id", "t", 0, null);
        assertThat(o.hasOpenSeat()).isFalse();
        assertThat(o.snapshot().seatsAvailable()).isZero();
    }

    @Test
    void enrollBeyondCapacityIsGuarded() {
        CourseOffering o = new CourseOffering("id", "t", 1, null);
        o.enroll("a");
        assertThatThrownBy(() -> o.enroll("b")).isInstanceOf(IllegalStateException.class);
        assertThat(o.snapshot().enrolledLearnerIds()).containsExactly("a");
    }

    @Test
    void reAddingToWaitlistDoesNotMoveOrDuplicate() {
        CourseOffering o = new CourseOffering("id", "t", 0, null);
        o.addToWaitlist("a");
        o.addToWaitlist("b");
        o.addToWaitlist("a");
        assertThat(o.waitlistedLearnerIds()).containsExactly("a", "b");
        assertThat(o.waitlistPositionOf("a")).isEqualTo(1);
        assertThat(o.waitlistPositionOf("b")).isEqualTo(2);
        assertThat(o.waitlistPositionOf("zzz")).isZero();
    }

    @Test
    void snapshotIsImmutableCopy() {
        CourseOffering o = new CourseOffering("id", "t", 1, "P");
        o.enroll("a");
        OfferingSnapshot s = o.snapshot();
        o.removeEnrolled("a");
        assertThat(s.enrolledLearnerIds()).containsExactly("a");
        assertThatThrownBy(() -> s.enrolledLearnerIds().add("x")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(s.prerequisiteCourseId()).isEqualTo("P");
    }
}
