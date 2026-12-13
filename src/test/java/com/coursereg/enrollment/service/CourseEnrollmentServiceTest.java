package com.coursereg.enrollment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.coursereg.enrollment.domain.CourseOffering;
import com.coursereg.enrollment.domain.DropOutcome;
import com.coursereg.enrollment.domain.DropStatus;
import com.coursereg.enrollment.domain.EnrollmentOutcome;
import com.coursereg.enrollment.domain.EnrollmentStatus;
import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.repository.InMemoryCourseOfferingRepository;
import com.coursereg.enrollment.repository.InMemoryLearnerRepository;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class CourseEnrollmentServiceTest {

    static final String OFFERING = "CS201";
    static final String PREREQ = "CS101";

    InMemoryCourseOfferingRepository offerings;
    InMemoryLearnerRepository learners;
    CourseEnrollmentService service;

    // ---------- helpers ----------

    void setUp(int capacity, String prerequisite) {
        offerings = new InMemoryCourseOfferingRepository();
        learners = new InMemoryLearnerRepository();
        offerings.save(new CourseOffering(OFFERING, "Course", capacity, prerequisite));
        service = new CourseEnrollmentService(offerings, learners, new CompletedCoursePrerequisiteChecker(learners));
    }

    void setUpWith(int capacity, String prerequisite, PrerequisiteChecker checker) {
        offerings = new InMemoryCourseOfferingRepository();
        learners = new InMemoryLearnerRepository();
        offerings.save(new CourseOffering(OFFERING, "Course", capacity, prerequisite));
        service = new CourseEnrollmentService(offerings, learners, checker);
    }

    void eligible(String... ids) {
        for (String id : ids) {
            learners.save(new Learner(id, Set.of(PREREQ)));
        }
    }

    void ineligible(String... ids) {
        for (String id : ids) {
            learners.save(new Learner(id, Set.of()));
        }
    }

    EnrollmentOutcome enroll(String id) {
        return service.enroll(OFFERING, id);
    }

    DropOutcome drop(String id) {
        return service.drop(OFFERING, id);
    }

    OfferingSnapshot snap() {
        return service.getOffering(OFFERING);
    }

    static void assertInvariants(OfferingSnapshot s) {
        assertThat(s.enrolledCount()).isLessThanOrEqualTo(s.capacity());
        assertThat(s.enrolledCount()).isEqualTo(s.enrolledLearnerIds().size());
        assertThat(s.seatsAvailable()).isEqualTo(s.capacity() - s.enrolledCount()).isGreaterThanOrEqualTo(0);
        assertThat(s.enrolledLearnerIds()).doesNotHaveDuplicates();
        assertThat(s.waitlistedLearnerIds()).doesNotHaveDuplicates();
        assertThat(java.util.Collections.disjoint(s.enrolledLearnerIds(), s.waitlistedLearnerIds())).isTrue();
        if (!s.waitlistedLearnerIds().isEmpty()) {
            assertThat(s.enrolledCount()).isEqualTo(s.capacity());
        }
    }

    @AfterEach
    void invariantsHoldAtEnd() {
        assertInvariants(snap());
    }

    // ---------- 1 ----------

    @Nested
    class AvailableCapacity {
        @Test
        void enrollSucceedsAndSeatsDecrement() {
            setUp(3, PREREQ);
            eligible("a", "b", "c");
            EnrollmentOutcome o = enroll("a");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(o.waitlistPosition()).isNull();
            assertThat(o.learnerId()).isEqualTo("a");
            assertThat(o.offeringId()).isEqualTo(OFFERING);
            assertThat(snap().seatsAvailable()).isEqualTo(2);
            enroll("b");
            assertThat(snap().seatsAvailable()).isEqualTo(1);
            assertInvariants(snap());
        }

        @Test
        void enrollingUpToExactCapacitySucceeds() {
            setUp(3, PREREQ);
            eligible("a", "b", "c");
            assertThat(enroll("a").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(enroll("b").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(enroll("c").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).containsExactly("a", "b", "c");
            assertThat(s.seatsAvailable()).isZero();
            assertThat(s.waitlistedLearnerIds()).isEmpty();
            assertInvariants(s);
        }
    }

    // ---------- 2 ----------

    @Nested
    class ZeroCapacity {
        @Test
        void eligibleLearnersAreWaitlistedInOrder() {
            setUp(0, PREREQ);
            eligible("a", "b", "c");
            EnrollmentOutcome a = enroll("a");
            EnrollmentOutcome b = enroll("b");
            EnrollmentOutcome c = enroll("c");
            assertThat(a.status()).isEqualTo(EnrollmentStatus.WAITLISTED);
            assertThat(a.waitlistPosition()).isEqualTo(1);
            assertThat(b.waitlistPosition()).isEqualTo(2);
            assertThat(c.waitlistPosition()).isEqualTo(3);
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).isEmpty();
            assertThat(s.waitlistedLearnerIds()).containsExactly("a", "b", "c");
            assertThat(s.seatsAvailable()).isZero();
            assertInvariants(s);
        }

        @Test
        void droppingAWaitlistedLearnerWorksAndNobodyIsPromoted() {
            setUp(0, PREREQ);
            eligible("a", "b", "c");
            enroll("a");
            enroll("b");
            enroll("c");
            DropOutcome d = drop("b");
            assertThat(d.status()).isEqualTo(DropStatus.REMOVED_FROM_WAITLIST);
            assertThat(d.promotedLearnerId()).isNull();
            assertThat(snap().waitlistedLearnerIds()).containsExactly("a", "c");
            assertThat(snap().enrolledLearnerIds()).isEmpty();
            assertInvariants(snap());
        }

        @Test
        void ineligibleLearnerIsStillNotEligible() {
            setUp(0, PREREQ);
            ineligible("x");
            assertThat(enroll("x").status()).isEqualTo(EnrollmentStatus.NOT_ELIGIBLE);
            assertThat(snap().waitlistedLearnerIds()).isEmpty();
        }
    }

    // ---------- 3 ----------

    @Nested
    class FullCapacity {
        @Test
        void overflowJoinsWaitlistInStrictFifoWithOneBasedPositions() {
            setUp(2, PREREQ);
            eligible("a", "b", "c", "d", "e");
            enroll("a");
            enroll("b");
            EnrollmentOutcome c = enroll("c");
            EnrollmentOutcome d = enroll("d");
            EnrollmentOutcome e = enroll("e");
            assertThat(c.status()).isEqualTo(EnrollmentStatus.WAITLISTED);
            assertThat(c.waitlistPosition()).isEqualTo(1);
            assertThat(d.waitlistPosition()).isEqualTo(2);
            assertThat(e.waitlistPosition()).isEqualTo(3);
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).containsExactly("a", "b");
            assertThat(s.waitlistedLearnerIds()).containsExactly("c", "d", "e");
            assertThat(s.seatsAvailable()).isZero();
            assertInvariants(s);
        }
    }

    // ---------- 4 ----------

    @Nested
    class Duplicates {
        @Test
        void reEnrollingEnrolledLearnerIsAlreadyEnrolledAndUsesNoExtraSeat() {
            setUp(2, PREREQ);
            eligible("a", "b");
            enroll("a");
            OfferingSnapshot before = snap();
            EnrollmentOutcome o = enroll("a");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.ALREADY_ENROLLED);
            assertThat(o.waitlistPosition()).isNull();
            assertThat(snap()).isEqualTo(before);
            assertThat(snap().seatsAvailable()).isEqualTo(1);
        }

        @Test
        void reEnrollingWaitlistedLearnerKeepsPositionAndOrder() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d");
            enroll("a");
            enroll("b");
            enroll("c");
            enroll("d");
            OfferingSnapshot before = snap();
            EnrollmentOutcome o = enroll("b");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.ALREADY_WAITLISTED);
            assertThat(o.waitlistPosition()).isEqualTo(1);
            EnrollmentOutcome o2 = enroll("c");
            assertThat(o2.status()).isEqualTo(EnrollmentStatus.ALREADY_WAITLISTED);
            assertThat(o2.waitlistPosition()).isEqualTo(2);
            assertThat(snap()).isEqualTo(before);
            assertThat(snap().waitlistedLearnerIds()).containsExactly("b", "c", "d");
        }

        @Test
        void alreadyWaitlistedDoesNotReEvaluateEligibility() {
            setUp(1, PREREQ);
            eligible("a", "b");
            enroll("a");
            enroll("b");
            ineligible("b");
            EnrollmentOutcome o = enroll("b");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.ALREADY_WAITLISTED);
            assertThat(snap().waitlistedLearnerIds()).containsExactly("b");
        }
    }

    // ---------- 5 ----------

    @Nested
    class FifoPromotion {
        @Test
        void dropPromotesEarliestWaitlisted() {
            setUp(1, PREREQ);
            eligible("a", "b", "c");
            enroll("a");
            enroll("b");
            enroll("c");
            DropOutcome d = drop("a");
            assertThat(d.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(d.promotedLearnerId()).isEqualTo("b");
            assertThat(d.removedIneligibleLearnerIds()).isEmpty();
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).containsExactly("b");
            assertThat(s.waitlistedLearnerIds()).containsExactly("c");
            assertInvariants(s);
        }

        @Test
        void successiveDropsPromoteInExactFifoOrder() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d", "e");
            for (String id : List.of("a", "b", "c", "d", "e")) {
                enroll(id);
            }
            assertThat(drop("a").promotedLearnerId()).isEqualTo("b");
            assertThat(drop("b").promotedLearnerId()).isEqualTo("c");
            assertThat(drop("c").promotedLearnerId()).isEqualTo("d");
            assertThat(snap().waitlistedLearnerIds()).containsExactly("e");
            assertThat(drop("d").promotedLearnerId()).isEqualTo("e");
            assertThat(snap().enrolledLearnerIds()).containsExactly("e");
            assertThat(snap().waitlistedLearnerIds()).isEmpty();
        }

        @Test
        void dropWithEmptyWaitlistFreesSeatAndSeatIsReusable() {
            setUp(2, PREREQ);
            eligible("a", "b", "c");
            enroll("a");
            enroll("b");
            DropOutcome d = drop("a");
            assertThat(d.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(d.promotedLearnerId()).isNull();
            assertThat(d.removedIneligibleLearnerIds()).isNotNull().isEmpty();
            assertThat(snap().seatsAvailable()).isEqualTo(1);
            assertThat(enroll("c").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(snap().enrolledLearnerIds()).containsExactlyInAnyOrder("b", "c");
        }
    }

    // ---------- 6 ----------

    @Nested
    class PrerequisiteAtEnrollment {
        @Test
        void notEligibleWithSeatsFree() {
            setUp(5, PREREQ);
            ineligible("x");
            EnrollmentOutcome o = enroll("x");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.NOT_ELIGIBLE);
            assertThat(o.waitlistPosition()).isNull();
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).isEmpty();
            assertThat(s.waitlistedLearnerIds()).isEmpty();
        }

        @Test
        void notEligibleWhenFullAndNeverWaitlisted() {
            setUp(1, PREREQ);
            eligible("a");
            ineligible("x");
            enroll("a");
            OfferingSnapshot before = snap();
            assertThat(enroll("x").status()).isEqualTo(EnrollmentStatus.NOT_ELIGIBLE);
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void nullPrerequisiteAcceptsLearnerWithNoCompletedCourses() {
            setUp(1, null);
            ineligible("x", "y");
            assertThat(enroll("x").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(enroll("y").status()).isEqualTo(EnrollmentStatus.WAITLISTED);
        }
    }

    // ---------- 7 ----------

    @Nested
    class IneligibleAtPromotion {
        @Test
        void frontLearnerIneligibleIsRemovedAndNextEligiblePromoted() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d");
            for (String id : List.of("a", "b", "c", "d")) {
                enroll(id);
            }
            ineligible("b");
            DropOutcome d = drop("a");
            assertThat(d.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(d.promotedLearnerId()).isEqualTo("c");
            assertThat(d.removedIneligibleLearnerIds()).containsExactly("b");
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).containsExactly("c");
            assertThat(s.waitlistedLearnerIds()).containsExactly("d");
            assertInvariants(s);
        }

        @Test
        void learnersBehindPromotedOneAreUntouchedEvenIfIneligible() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d", "e");
            for (String id : List.of("a", "b", "c", "d", "e")) {
                enroll(id);
            }
            ineligible("d"); // behind the promoted one: must not be evaluated/removed
            DropOutcome o = drop("a");
            assertThat(o.promotedLearnerId()).isEqualTo("b");
            assertThat(o.removedIneligibleLearnerIds()).isEmpty();
            assertThat(snap().waitlistedLearnerIds()).containsExactly("c", "d", "e");
        }

        @Test
        void severalIneligibleAheadOfEligibleOne() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d", "e", "f");
            for (String id : List.of("a", "b", "c", "d", "e", "f")) {
                enroll(id);
            }
            ineligible("b", "c", "d");
            DropOutcome o = drop("a");
            assertThat(o.promotedLearnerId()).isEqualTo("e");
            assertThat(o.removedIneligibleLearnerIds()).containsExactly("b", "c", "d");
            assertThat(snap().enrolledLearnerIds()).containsExactly("e");
            assertThat(snap().waitlistedLearnerIds()).containsExactly("f");
        }

        @Test
        void allWaitlistedIneligibleAreRemovedSeatOpenAndLaterEnrollTakesSeatDirectly() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "n");
            enroll("a");
            enroll("b");
            enroll("c");
            ineligible("b", "c");
            DropOutcome o = drop("a");
            assertThat(o.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(o.promotedLearnerId()).isNull();
            assertThat(o.removedIneligibleLearnerIds()).containsExactly("b", "c");
            OfferingSnapshot s = snap();
            assertThat(s.enrolledLearnerIds()).isEmpty();
            assertThat(s.waitlistedLearnerIds()).isEmpty();
            assertThat(s.seatsAvailable()).isEqualTo(1);
            assertInvariants(s);

            EnrollmentOutcome n = enroll("n");
            assertThat(n.status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(snap().enrolledLearnerIds()).containsExactly("n");
        }

        @Test
        void removedLearnerWhoRegainsEligibilityJoinsBackOfQueue() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d");
            for (String id : List.of("a", "b", "c", "d")) {
                enroll(id);
            }
            ineligible("b");
            drop("a"); // b removed, c promoted, d waits
            eligible("b");
            EnrollmentOutcome o = enroll("b");
            assertThat(o.status()).isEqualTo(EnrollmentStatus.WAITLISTED);
            assertThat(o.waitlistPosition()).isEqualTo(2);
            assertThat(snap().waitlistedLearnerIds()).containsExactly("d", "b");
        }

        @Test
        void removedLearnerWhoRegainsEligibilityTakesFreeSeat() {
            setUp(1, PREREQ);
            eligible("a", "b");
            enroll("a");
            enroll("b");
            ineligible("b");
            drop("a");
            assertThat(snap().seatsAvailable()).isEqualTo(1);
            eligible("b");
            assertThat(enroll("b").status()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(snap().enrolledLearnerIds()).containsExactly("b");
        }
    }

    // ---------- 8 ----------

    @Nested
    class InvalidRequestsAndRepeatedDrops {
        @Test
        void unknownOfferingThrows() {
            setUp(1, PREREQ);
            eligible("a");
            assertThatThrownBy(() -> service.enroll("nope", "a")).isInstanceOf(OfferingNotFoundException.class);
            assertThatThrownBy(() -> service.drop("nope", "a")).isInstanceOf(OfferingNotFoundException.class);
            assertThatThrownBy(() -> service.getOffering("nope")).isInstanceOf(OfferingNotFoundException.class);
        }

        @Test
        void nullAndBlankIdsAreInvalid() {
            setUp(1, PREREQ);
            eligible("a");
            OfferingSnapshot before = snap();
            for (String bad : new String[] {null, "", "   "}) {
                assertThatThrownBy(() -> service.enroll(bad, "a")).isInstanceOf(InvalidRequestException.class);
                assertThatThrownBy(() -> service.enroll(OFFERING, bad)).isInstanceOf(InvalidRequestException.class);
                assertThatThrownBy(() -> service.drop(bad, "a")).isInstanceOf(InvalidRequestException.class);
                assertThatThrownBy(() -> service.drop(OFFERING, bad)).isInstanceOf(InvalidRequestException.class);
                assertThatThrownBy(() -> service.getOffering(bad)).isInstanceOf(InvalidRequestException.class);
            }
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void blankIdsAreCheckedBeforeOfferingLookup() {
            setUp(1, PREREQ);
            assertThatThrownBy(() -> service.enroll("nope", " ")).isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void blankIdMessagesNameTheOffendingArgument() {
            setUp(1, PREREQ);
            eligible("a");
            assertThatThrownBy(() -> service.enroll(" ", "a"))
                    .isInstanceOf(InvalidRequestException.class).hasMessage("Offering id must not be blank");
            assertThatThrownBy(() -> service.enroll(OFFERING, null))
                    .isInstanceOf(InvalidRequestException.class).hasMessage("Learner id must not be blank");
            assertThatThrownBy(() -> service.drop("", "a"))
                    .isInstanceOf(InvalidRequestException.class).hasMessage("Offering id must not be blank");
            assertThatThrownBy(() -> service.drop(OFFERING, " "))
                    .isInstanceOf(InvalidRequestException.class).hasMessage("Learner id must not be blank");
            assertThatThrownBy(() -> service.getOffering(" "))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessage("Offering id must not be blank")
                    .message().doesNotContainIgnoringCase("learner");
        }

        @Test
        void unknownOfferingIsReportedBeforeUnknownLearner() {
            setUp(1, PREREQ);
            assertThatThrownBy(() -> service.enroll("nope", "ghost")).isInstanceOf(OfferingNotFoundException.class);
        }

        @Test
        void blankLearnerIdIsReportedBeforeUnknownOffering() {
            setUp(1, PREREQ);
            assertThatThrownBy(() -> service.enroll("nope", " ")).isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> service.drop("nope", " ")).isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void enrolledLearnerWhoLostPrerequisiteIsStillAlreadyEnrolled() {
            setUp(1, PREREQ);
            eligible("a");
            enroll("a");
            ineligible("a");
            OfferingSnapshot before = snap();
            assertThat(enroll("a").status()).isEqualTo(EnrollmentStatus.ALREADY_ENROLLED);
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void unknownLearnerOnEnrollThrowsAndStateUnchanged() {
            setUp(1, PREREQ);
            eligible("a");
            enroll("a");
            OfferingSnapshot before = snap();
            assertThatThrownBy(() -> enroll("ghost")).isInstanceOf(LearnerNotFoundException.class);
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void dropNeverRegisteredIsNotRegisteredAndStateUnchanged() {
            setUp(1, PREREQ);
            eligible("a", "b", "z");
            enroll("a");
            enroll("b");
            OfferingSnapshot before = snap();
            DropOutcome d = drop("z");
            assertThat(d.status()).isEqualTo(DropStatus.NOT_REGISTERED);
            assertThat(d.promotedLearnerId()).isNull();
            assertThat(d.removedIneligibleLearnerIds()).isEmpty();
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void dropOfLearnerUnknownToLearnerStoreIsNotRegisteredNotAnException() {
            setUp(1, PREREQ);
            OfferingSnapshot before = snap();
            assertThat(drop("ghost").status()).isEqualTo(DropStatus.NOT_REGISTERED);
            assertThat(snap()).isEqualTo(before);
        }

        @Test
        void droppingSameEnrolledLearnerTwiceDoesNotPromoteSecondWaitlisted() {
            setUp(1, PREREQ);
            eligible("a", "b", "c");
            enroll("a");
            enroll("b");
            enroll("c");
            DropOutcome first = drop("a");
            assertThat(first.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(first.promotedLearnerId()).isEqualTo("b");
            OfferingSnapshot afterFirst = snap();
            DropOutcome second = drop("a");
            assertThat(second.status()).isEqualTo(DropStatus.NOT_REGISTERED);
            assertThat(second.promotedLearnerId()).isNull();
            assertThat(snap()).isEqualTo(afterFirst);
            assertThat(snap().enrolledLearnerIds()).containsExactly("b");
            assertThat(snap().waitlistedLearnerIds()).containsExactly("c");
        }

        @Test
        void dropWaitlistedLearnerRemovesItPreservesOrderNoPromotion() {
            setUp(1, PREREQ);
            eligible("a", "b", "c", "d");
            for (String id : List.of("a", "b", "c", "d")) {
                enroll(id);
            }
            DropOutcome d = drop("c");
            assertThat(d.status()).isEqualTo(DropStatus.REMOVED_FROM_WAITLIST);
            assertThat(d.promotedLearnerId()).isNull();
            assertThat(d.removedIneligibleLearnerIds()).isEmpty();
            assertThat(snap().enrolledLearnerIds()).containsExactly("a");
            assertThat(snap().waitlistedLearnerIds()).containsExactly("b", "d");
            // dropping again is NOT_REGISTERED
            assertThat(drop("c").status()).isEqualTo(DropStatus.NOT_REGISTERED);
            assertThat(snap().waitlistedLearnerIds()).containsExactly("b", "d");
        }

        @Test
        void droppedEnrolledLearnerCanReEnroll() {
            setUp(1, PREREQ);
            eligible("a");
            enroll("a");
            drop("a");
            assertThat(enroll("a").status()).isEqualTo(EnrollmentStatus.ENROLLED);
        }
    }

    // ---------- 9 ----------

    @Nested
    class Atomicity {
        @Test
        void checkerThrowingAfterIneligibleEntriesWereSeenLeavesEverythingIntact() {
            AtomicBoolean explode = new AtomicBoolean(false);
            // b is ineligible (collected for removal), then c throws.
            setUpWith(1, PREREQ, (learnerId, prereq) -> {
                if (!explode.get()) {
                    return true;
                }
                if (learnerId.equals("b")) {
                    return false;
                }
                throw new IllegalStateException("boom");
            });
            eligible("a", "b", "c", "d");
            for (String id : List.of("a", "b", "c", "d")) {
                enroll(id);
            }
            OfferingSnapshot before = snap();
            explode.set(true);

            assertThatThrownBy(() -> drop("a")).isInstanceOf(IllegalStateException.class).hasMessage("boom");

            assertThat(snap()).isEqualTo(before);
            assertThat(snap().enrolledLearnerIds()).containsExactly("a");
            assertThat(snap().waitlistedLearnerIds()).containsExactly("b", "c", "d");
            assertInvariants(snap());
        }

        @Test
        @Timeout(10)
        void lockIsReleasedAfterFailureSoAnotherThreadCanProceed() throws Exception {
            AtomicBoolean explode = new AtomicBoolean(false);
            setUpWith(1, PREREQ, (learnerId, prereq) -> {
                if (explode.get()) {
                    throw new IllegalStateException("boom");
                }
                return true;
            });
            eligible("a", "b", "c");
            enroll("a");
            enroll("b");
            explode.set(true);
            assertThatThrownBy(() -> drop("a")).isInstanceOf(IllegalStateException.class);
            explode.set(false);

            ExecutorService ex = Executors.newSingleThreadExecutor();
            try {
                Future<EnrollmentOutcome> f = ex.submit(() -> enroll("c"));
                EnrollmentOutcome o = f.get(5, TimeUnit.SECONDS);
                assertThat(o.status()).isEqualTo(EnrollmentStatus.WAITLISTED);
                Future<OfferingSnapshot> g = ex.submit(CourseEnrollmentServiceTest.this::snap);
                assertThat(g.get(5, TimeUnit.SECONDS).waitlistedLearnerIds()).containsExactly("b", "c");
            } finally {
                ex.shutdownNow();
            }
        }

        @Test
        @Timeout(10)
        void checkerThrowingOnEnrollLeavesStateUntouchedAndLockReleased() throws Exception {
            AtomicBoolean explode = new AtomicBoolean(true);
            setUpWith(1, PREREQ, (learnerId, prereq) -> {
                if (explode.get()) {
                    throw new IllegalStateException("boom");
                }
                return true;
            });
            eligible("a");
            OfferingSnapshot before = snap();
            assertThatThrownBy(() -> enroll("a")).isInstanceOf(IllegalStateException.class);
            assertThat(snap()).isEqualTo(before);
            explode.set(false);

            ExecutorService ex = Executors.newSingleThreadExecutor();
            try {
                Future<EnrollmentOutcome> f = ex.submit(() -> enroll("a"));
                assertThat(f.get(5, TimeUnit.SECONDS).status()).isEqualTo(EnrollmentStatus.ENROLLED);
            } finally {
                ex.shutdownNow();
            }
        }
    }
}
