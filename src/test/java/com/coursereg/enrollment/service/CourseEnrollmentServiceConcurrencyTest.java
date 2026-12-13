package com.coursereg.enrollment.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.coursereg.enrollment.domain.CourseOffering;
import com.coursereg.enrollment.domain.DropOutcome;
import com.coursereg.enrollment.domain.DropStatus;
import com.coursereg.enrollment.domain.EnrollmentOutcome;
import com.coursereg.enrollment.domain.EnrollmentStatus;
import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.repository.InMemoryCourseOfferingRepository;
import com.coursereg.enrollment.repository.InMemoryLearnerRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class CourseEnrollmentServiceConcurrencyTest {

    static final String OFFERING = "CS201";
    static final String PREREQ = "CS101";

    InMemoryLearnerRepository learners;
    CourseEnrollmentService service;

    void setUp(int capacity, int learnerCount) {
        InMemoryCourseOfferingRepository offerings = new InMemoryCourseOfferingRepository();
        learners = new InMemoryLearnerRepository();
        offerings.save(new CourseOffering(OFFERING, "Course", capacity, PREREQ));
        for (int i = 0; i < learnerCount; i++) {
            learners.save(new Learner("L" + i, Set.of(PREREQ)));
        }
        service = new CourseEnrollmentService(offerings, learners, new CompletedCoursePrerequisiteChecker(learners));
    }

    /** Runs all tasks concurrently behind a start gun; rethrows any worker exception. */
    static <T> List<T> race(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> t : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return t.call();
                }));
            }
            assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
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

    static void assertDisjoint(java.util.Collection<String> a, java.util.Collection<String> b) {
        assertThat(java.util.Collections.disjoint(a, b)).as("%s and %s overlap", a, b).isTrue();
    }

    @RepeatedTest(5)
    void distinctLearnersRaceForCapacity() throws Exception {
        int n = 50;
        int c = 10;
        setUp(c, n);
        List<Callable<EnrollmentOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String id = "L" + i;
            tasks.add(() -> service.enroll(OFFERING, id));
        }
        List<EnrollmentOutcome> results = race(tasks);

        assertThat(results.stream().filter(o -> o.status() == EnrollmentStatus.ENROLLED)).hasSize(c);
        List<EnrollmentOutcome> waitlisted =
                results.stream().filter(o -> o.status() == EnrollmentStatus.WAITLISTED).toList();
        assertThat(waitlisted).hasSize(n - c);
        assertThat(waitlisted.stream().map(EnrollmentOutcome::waitlistPosition).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(
                        java.util.stream.IntStream.rangeClosed(1, n - c).boxed().toList());

        OfferingSnapshot s = service.getOffering(OFFERING);
        assertInvariants(s);
        assertThat(s.enrolledLearnerIds()).hasSize(c);
        assertThat(s.waitlistedLearnerIds()).hasSize(n - c);
        // reported positions agree with the final queue order
        for (EnrollmentOutcome o : waitlisted) {
            assertThat(s.waitlistedLearnerIds().indexOf(o.learnerId()) + 1).isEqualTo(o.waitlistPosition());
        }
    }

    @RepeatedTest(5)
    void sameLearnerEnrollsManyTimesAtOnceYieldsOneRecord() throws Exception {
        setUp(5, 1);
        List<Callable<EnrollmentOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            tasks.add(() -> service.enroll(OFFERING, "L0"));
        }
        List<EnrollmentOutcome> results = race(tasks);
        assertThat(results.stream().filter(o -> o.status() == EnrollmentStatus.ENROLLED)).hasSize(1);
        assertThat(results.stream().filter(o -> o.status() == EnrollmentStatus.ALREADY_ENROLLED)).hasSize(39);
        OfferingSnapshot s = service.getOffering(OFFERING);
        assertThat(s.enrolledLearnerIds()).containsExactly("L0");
        assertThat(s.waitlistedLearnerIds()).isEmpty();
        assertInvariants(s);
    }

    @RepeatedTest(5)
    void sameLearnerEnrollsManyTimesWhileFullYieldsOneWaitlistRecord() throws Exception {
        setUp(0, 1);
        List<Callable<EnrollmentOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            tasks.add(() -> service.enroll(OFFERING, "L0"));
        }
        List<EnrollmentOutcome> results = race(tasks);
        assertThat(results.stream().filter(o -> o.status() == EnrollmentStatus.WAITLISTED)).hasSize(1);
        assertThat(results.stream().filter(o -> o.status() == EnrollmentStatus.ALREADY_WAITLISTED)).hasSize(39);
        assertThat(results).allSatisfy(o -> assertThat(o.waitlistPosition()).isEqualTo(1));
        OfferingSnapshot s = service.getOffering(OFFERING);
        assertThat(s.waitlistedLearnerIds()).containsExactly("L0");
        assertInvariants(s);
    }

    @RepeatedTest(5)
    void mixedConcurrentDropsAndEnrollsKeepInvariantsAndAccounting() throws Exception {
        int capacity = 8;
        int n = 60;
        setUp(capacity, n);
        // Pre-fill: first 8 enrolled, next 12 waitlisted.
        for (int i = 0; i < 20; i++) {
            service.enroll(OFFERING, "L" + i);
        }
        OfferingSnapshot start = service.getOffering(OFFERING);
        assertThat(start.enrolledCount()).isEqualTo(capacity);
        assertThat(start.waitlistedLearnerIds()).hasSize(12);

        List<Callable<Object>> tasks = new ArrayList<>();
        // drop 5 enrolled + 4 waitlisted; enroll 40 new learners (20..59) concurrently
        for (int i = 0; i < 5; i++) {
            String id = "L" + i;
            tasks.add(() -> service.drop(OFFERING, id));
        }
        for (int i = 8; i < 12; i++) {
            String id = "L" + i;
            tasks.add(() -> service.drop(OFFERING, id));
        }
        for (int i = 20; i < n; i++) {
            String id = "L" + i;
            tasks.add(() -> service.enroll(OFFERING, id));
        }
        List<Object> results = race(tasks);

        List<DropOutcome> drops = results.stream().filter(DropOutcome.class::isInstance)
                .map(DropOutcome.class::cast).toList();
        List<EnrollmentOutcome> enrolls = results.stream().filter(EnrollmentOutcome.class::isInstance)
                .map(EnrollmentOutcome.class::cast).toList();

        // Every drop targeted a registered learner, so each succeeds in one way or the other.
        // A waitlisted learner may be promoted by a concurrent drop before its own drop runs,
        // so the DROPPED / REMOVED_FROM_WAITLIST split is timing dependent; the total is not.
        assertThat(drops.stream().filter(d -> d.status() == DropStatus.DROPPED).count()).isBetween(5L, 9L);
        assertThat(drops).hasSize(9);
        assertThat(drops.stream().filter(d -> d.status() == DropStatus.NOT_REGISTERED)).isEmpty();
        // All 40 new enrolls are first-time requests for distinct learners.
        assertThat(enrolls.stream().filter(o -> o.status() == EnrollmentStatus.ENROLLED
                || o.status() == EnrollmentStatus.WAITLISTED)).hasSize(40);

        OfferingSnapshot s = service.getOffering(OFFERING);
        assertInvariants(s);

        Set<String> promoted = drops.stream().map(DropOutcome::promotedLearnerId)
                .filter(p -> p != null).collect(Collectors.toSet());
        // no learner promoted twice
        assertThat(drops.stream().map(DropOutcome::promotedLearnerId).filter(p -> p != null).toList())
                .doesNotHaveDuplicates();

        Set<String> enrolledFinal = new HashSet<>(s.enrolledLearnerIds());
        Set<String> waitFinal = new HashSet<>(s.waitlistedLearnerIds());
        // dropped learners are gone from both lists (never re-requested)
        for (int i : new int[] {0, 1, 2, 3, 4, 8, 9, 10, 11}) {
            assertThat(enrolledFinal).doesNotContain("L" + i);
            assertThat(waitFinal).doesNotContain("L" + i);
        }
        // everyone who was never dropped is registered somewhere exactly once
        Set<String> expectedRegistered = new HashSet<>();
        for (int i = 0; i < n; i++) {
            if (!(i < 5 || (i >= 8 && i < 12))) {
                expectedRegistered.add("L" + i);
            }
        }
        Set<String> actualRegistered = new HashSet<>(enrolledFinal);
        actualRegistered.addAll(waitFinal);
        assertThat(actualRegistered).isEqualTo(expectedRegistered);
        assertThat(enrolledFinal.size() + waitFinal.size()).isEqualTo(expectedRegistered.size());
        // Promoted learners must be enrolled now (nobody drops them afterwards)
        // (a promoted learner may itself have been dropped later by the concurrent drops of L8..L11)
        Set<String> droppedIds = Set.of("L8", "L9", "L10", "L11");
        assertThat(enrolledFinal).containsAll(
                promoted.stream().filter(p -> !droppedIds.contains(p)).collect(Collectors.toSet()));
        // 51 registered for 8 seats: full, rest waitlisted
        assertThat(s.enrolledCount()).isEqualTo(capacity);
        assertThat(s.waitlistedLearnerIds()).hasSize(expectedRegistered.size() - capacity);
    }

    @RepeatedTest(5)
    void dropsRaceEnrollsWhileSomeWaitlistedLearnersAreIneligible() throws Exception {
        int capacity = 6;
        setUp(capacity, 46);
        // Pre-fill: L0..L5 enrolled, L6..L25 waitlisted.
        for (int i = 0; i < 26; i++) {
            service.enroll(OFFERING, "L" + i);
        }
        // Every second waitlisted learner (L6, L8, ..., L24) loses the prerequisite.
        Set<String> ineligible = new HashSet<>();
        for (int i = 6; i < 26; i += 2) {
            ineligible.add("L" + i);
            learners.save(new Learner("L" + i, Set.of()));
        }

        List<Callable<Object>> tasks = new ArrayList<>();
        Set<String> dropped = Set.of("L0", "L1", "L2", "L3");
        for (String id : dropped) {
            tasks.add(() -> service.drop(OFFERING, id));
        }
        for (int i = 26; i < 46; i++) {
            String id = "L" + i;
            tasks.add(() -> service.enroll(OFFERING, id));
        }
        List<Object> results = race(tasks);

        List<DropOutcome> drops = results.stream().filter(DropOutcome.class::isInstance)
                .map(DropOutcome.class::cast).toList();
        List<EnrollmentOutcome> enrolls = results.stream().filter(EnrollmentOutcome.class::isInstance)
                .map(EnrollmentOutcome.class::cast).toList();
        assertThat(drops).hasSize(4).allSatisfy(d -> assertThat(d.status()).isEqualTo(DropStatus.DROPPED));
        assertThat(enrolls).hasSize(20).allSatisfy(o -> assertThat(o.status())
                .isIn(EnrollmentStatus.ENROLLED, EnrollmentStatus.WAITLISTED));

        List<String> promoted = drops.stream().map(DropOutcome::promotedLearnerId)
                .filter(p -> p != null).toList();
        List<String> removed = drops.stream().flatMap(d -> d.removedIneligibleLearnerIds().stream()).toList();
        List<String> enrolledByRequest = enrolls.stream().filter(o -> o.status() == EnrollmentStatus.ENROLLED)
                .map(EnrollmentOutcome::learnerId).toList();

        // Each promoted, removed, or directly enrolled learner is reported exactly once overall.
        assertThat(promoted).doesNotHaveDuplicates();
        assertThat(removed).doesNotHaveDuplicates();
        assertDisjoint(promoted, removed);
        assertDisjoint(promoted, ineligible);
        assertDisjoint(promoted, enrolledByRequest);
        assertThat(ineligible).containsAll(removed);

        OfferingSnapshot s = service.getOffering(OFFERING);
        assertInvariants(s);
        assertDisjoint(s.enrolledLearnerIds(), ineligible);
        assertThat(s.enrolledLearnerIds()).containsAll(promoted).containsAll(enrolledByRequest);
        assertDisjoint(s.enrolledLearnerIds(), dropped);

        Set<String> expectedRegistered = new HashSet<>();
        for (int i = 0; i < 46; i++) {
            expectedRegistered.add("L" + i);
        }
        expectedRegistered.removeAll(dropped);
        expectedRegistered.removeAll(removed);
        Set<String> actualRegistered = new HashSet<>(s.enrolledLearnerIds());
        actualRegistered.addAll(s.waitlistedLearnerIds());
        assertThat(actualRegistered).isEqualTo(expectedRegistered);
        assertThat(s.enrolledCount() + s.waitlistedLearnerIds().size()).isEqualTo(42 - removed.size());
        // Removed learners are in neither list; ineligible learners that were not scanned are still queued.
        assertDisjoint(actualRegistered, removed);
        assertThat(s.waitlistedLearnerIds()).containsAll(
                ineligible.stream().filter(id -> !removed.contains(id)).toList());
    }

    @RepeatedTest(5)
    void manyThreadsDropSameEnrolledLearnerPromotesExactlyOne() throws Exception {
        setUp(1, 6);
        for (int i = 0; i < 6; i++) {
            service.enroll(OFFERING, "L" + i);
        }
        List<Callable<DropOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            tasks.add(() -> service.drop(OFFERING, "L0"));
        }
        List<DropOutcome> results = race(tasks);
        assertThat(results.stream().filter(d -> d.status() == DropStatus.DROPPED)).hasSize(1);
        assertThat(results.stream().filter(d -> d.status() == DropStatus.NOT_REGISTERED)).hasSize(29);
        List<String> promoted = results.stream().map(DropOutcome::promotedLearnerId)
                .filter(p -> p != null).toList();
        assertThat(promoted).containsExactly("L1");
        OfferingSnapshot s = service.getOffering(OFFERING);
        assertThat(s.enrolledLearnerIds()).containsExactly("L1");
        assertThat(s.waitlistedLearnerIds()).containsExactly("L2", "L3", "L4", "L5");
        assertInvariants(s);
    }
}
