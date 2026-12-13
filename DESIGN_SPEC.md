# Design Specification: Course Enrollment, Drop, and FIFO Waitlist Promotion

## 1. Scope and service boundary

This service implements one slice of course registration for a single course offering:

- enroll a learner,
- drop a learner,
- promote from a FIFO waitlist when a seat opens.

It is a Spring Boot 3.5 / Java 25 / Maven application with an in-memory store. It has no product frontend, catalog, payments, authentication, database, multi-term logic, deployment configuration, or configurable policy engine.

Swagger UI is included as generated API documentation (section 7); it is not a product frontend.

One offering and a small set of learners are seeded from `application.yml` at startup. The code is keyed by offering ID, so it does not assume the ID, but only one offering is configured. Seed data is loaded while the application context starts, before the server accepts requests. Invalid seed configuration (missing offering, blank offering ID, negative capacity) fails startup.

## 2. Components

Base package: `com.coursereg.enrollment`.

| Package | Type | Responsibility |
| --- | --- | --- |
| `domain` | `CourseOffering` | Mutable aggregate: capacity, prerequisite course, enrolled set, waitlist. Not thread-safe by itself; only the service mutates it, under the offering's lock. |
| `domain` | `Learner` | Record: learner ID and the set of completed course IDs. |
| `domain` | `EnrollmentOutcome`, `EnrollmentStatus` | Result of an enroll request. |
| `domain` | `DropOutcome`, `DropStatus` | Result of a drop request. |
| `domain` | `OfferingSnapshot` | Immutable read view of an offering. |
| `service` | `CourseEnrollmentService` | All state transitions, locking, and invariant enforcement. |
| `service` | `PrerequisiteChecker` | Functional interface for the eligibility rule. |
| `service` | `CompletedCoursePrerequisiteChecker` | The one implemented rule (section 5). |
| `service` | `OfferingNotFoundException`, `LearnerNotFoundException`, `InvalidRequestException` | Request-level failures. |
| `repository` | `CourseOfferingRepository`, `InMemoryCourseOfferingRepository` | Offering store backed by `ConcurrentHashMap`. |
| `repository` | `LearnerRepository`, `InMemoryLearnerRepository` | Learner store backed by `ConcurrentHashMap`. |
| `config` | `EnrollmentProperties`, `SeedDataLoader` | Binds the `enrollment.*` properties and seeds the repositories at startup. |
| `config` | `OpenApiConfig` | Supplies the OpenAPI title, version, and description (seed data and waitlist policy) for the generated documentation. Documentation only. |
| `api` | `EnrollmentController`, `EnrollRequest` | Thin REST layer; maps outcomes to HTTP responses. |
| `api` | `RejectedOutcomeException` | Package-private. Thrown by the controller for `NOT_ELIGIBLE` and `NOT_REGISTERED`; carries the HTTP status, `code`, and message so the handler renders them like every other error. |
| `api` | `GlobalExceptionHandler` | Extends `ResponseEntityExceptionHandler`. Maps every exception, including framework and unexpected ones, to a `ProblemDetail` response. |

## 3. Data model

`CourseOffering`

| Field | Type | Notes |
| --- | --- | --- |
| `id` | `String` | Non-blank. |
| `title` | `String` | Display only. |
| `capacity` | `int` | `>= 0`. Fixed after creation. |
| `prerequisiteCourseId` | `String`, nullable | `null` means no prerequisite. |
| `enrolled` | `Set<String>` | Learner IDs holding a seat. Backed by a `LinkedHashSet`. |
| `waitlist` | `Set<String>` | Learner IDs in arrival order. Backed by a `LinkedHashSet`. |

The `LinkedHashSet` implementation gives O(1) membership checks and removal, keeps insertion order, and cannot hold duplicates. Re-adding an existing element does not move it, so a duplicate request cannot change a queue position.

`Learner(String id, Set<String> completedCourseIds)`.

Result types:

```java
enum EnrollmentStatus { ENROLLED, WAITLISTED, ALREADY_ENROLLED, ALREADY_WAITLISTED, NOT_ELIGIBLE }

record EnrollmentOutcome(String offeringId, String learnerId, EnrollmentStatus status,
                         Integer waitlistPosition, String message) {}

enum DropStatus { DROPPED, REMOVED_FROM_WAITLIST, NOT_REGISTERED }

record DropOutcome(String offeringId, String learnerId, DropStatus status,
                   String promotedLearnerId, List<String> removedIneligibleLearnerIds, String message) {}

record OfferingSnapshot(String offeringId, String title, int capacity, String prerequisiteCourseId,
                        int enrolledCount, int seatsAvailable,
                        List<String> enrolledLearnerIds, List<String> waitlistedLearnerIds) {}
```

- `waitlistPosition` is 1-based and set only for `WAITLISTED` and `ALREADY_WAITLISTED`; otherwise `null`.
- `promotedLearnerId` is `null` when nobody was promoted.
- `removedIneligibleLearnerIds` is never `null`; it is empty unless the promotion scan removed learners (section 6).

## 4. Invariants

These hold after every operation, including failed ones:

1. **Capacity bound:** `0 <= enrolled.size() <= capacity`.
2. **Uniqueness:** a learner ID appears at most once in `enrolled`, at most once in `waitlist`, and never in both.
3. **FIFO order:** the waitlist keeps arrival order. Duplicate requests never change a position.
4. **Atomicity:** an enroll or a drop, including any promotion it triggers, either applies completely or not at all.
5. **No idle seat behind a queue:** if the waitlist is non-empty, the offering is full (`enrolled.size() == capacity`). This follows from the skip-and-remove policy in section 6.

## 5. Prerequisite rule

A learner is eligible for an offering when either:

- the offering has no prerequisite (`prerequisiteCourseId == null`), or
- the learner's `completedCourseIds` contains the offering's `prerequisiteCourseId`.

```java
@FunctionalInterface
public interface PrerequisiteChecker {
    boolean isEligible(String learnerId, String prerequisiteCourseId);
}
```

`CompletedCoursePrerequisiteChecker` reads the learner from `LearnerRepository`. A learner that is not in the repository is not eligible.

Eligibility is evaluated at exactly two moments:

- when a new enroll request is processed, and
- when a waitlisted learner is considered for promotion.

It is read live each time; no eligibility snapshot is stored on the waitlist. A learner who was eligible when they joined the waitlist can therefore be ineligible when a seat opens.

## 6. Behavior

### Enroll

`EnrollmentOutcome enroll(String offeringId, String learnerId)`

Checks run in this order:

1. `offeringId` or `learnerId` is null or blank: throw `InvalidRequestException`.
2. Offering does not exist: throw `OfferingNotFoundException`.
3. Learner does not exist: throw `LearnerNotFoundException`.
4. Under the offering's lock:
   1. Already enrolled: return `ALREADY_ENROLLED`. No change.
   2. Already waitlisted: return `ALREADY_WAITLISTED` with the current position. No change. Eligibility is not re-evaluated here.
   3. Not eligible: return `NOT_ELIGIBLE`. The learner is neither enrolled nor waitlisted, whether or not seats are free.
   4. `enrolled.size() < capacity`: enroll; return `ENROLLED`.
   5. Otherwise: append to the waitlist; return `WAITLISTED` with the position.

### Drop

`DropOutcome drop(String offeringId, String learnerId)`

1. Same validation as steps 1 and 2 of enroll. The learner is not looked up in the learner repository; membership in the offering decides the result.
2. Under the offering's lock:
   - **Enrolled:** remove from `enrolled`, then run the promotion scan below. Return `DROPPED` with the promoted learner (if any) and the removed ineligible learners (if any).
   - **Waitlisted:** remove from the waitlist. The order of the remaining entries is unchanged and no promotion runs. Return `REMOVED_FROM_WAITLIST`.
   - **Neither** (never registered, or already dropped): return `NOT_REGISTERED`. No change.

### Promotion policy: skip-and-remove

When a drop frees a seat, the waitlist is scanned from the front:

- An ineligible learner is removed from the waitlist and the scan continues.
- The first eligible learner is removed from the waitlist and enrolled. The scan stops; learners behind them are not evaluated.
- If no waitlisted learner is eligible, all of them are removed, nobody is promoted, and the seat stays open.

Rationale:

- An ineligible learner never blocks the queue and is never promoted.
- The waitlist only contains learners who were eligible the last time they were evaluated, which gives invariant 5: an open seat never sits behind a non-empty queue.
- A removed learner who becomes eligible again sends a new enroll request and joins at the back. This is the cost of the policy: they lose their earlier position. The alternative (skip-and-retain) keeps the position but leaves ineligible entries in the queue indefinitely and allows an open seat with a non-empty waitlist, which then needs an extra trigger to promote a learner whose eligibility is restored.

The scan computes its full result (who is removed, who is promoted) before it changes anything. If the prerequisite check throws, the offering is left exactly as it was, including the dropped learner's seat.

## 7. REST API

All bodies are JSON. Errors use RFC 9457 `ProblemDetail` (`application/problem+json`) with an extra `code` property.

| Method and path | Body | Success |
| --- | --- | --- |
| `POST /api/offerings/{offeringId}/enrollments` | `{"learnerId": "..."}` | `EnrollmentOutcome` |
| `DELETE /api/offerings/{offeringId}/enrollments/{learnerId}` | none | `DropOutcome` |
| `GET /api/offerings/{offeringId}` | none | `OfferingSnapshot` |

Status mapping:

| Result | HTTP | Body |
| --- | --- | --- |
| `ENROLLED` | 201 Created | `EnrollmentOutcome` |
| `WAITLISTED` | 202 Accepted | `EnrollmentOutcome` |
| `ALREADY_ENROLLED`, `ALREADY_WAITLISTED` | 200 OK | `EnrollmentOutcome` |
| `NOT_ELIGIBLE` | 422 Unprocessable Entity | `ProblemDetail`, `code = PREREQUISITE_NOT_MET` |
| `DROPPED`, `REMOVED_FROM_WAITLIST` | 200 OK | `DropOutcome` |
| `NOT_REGISTERED` | 409 Conflict | `ProblemDetail`, `code = NOT_REGISTERED` |
| Missing or blank `learnerId`, malformed JSON | 400 Bad Request | `ProblemDetail`, `code = INVALID_REQUEST` |
| Unknown offering | 404 Not Found | `ProblemDetail`, `code = OFFERING_NOT_FOUND` |
| Unknown learner on enroll | 404 Not Found | `ProblemDetail`, `code = LEARNER_NOT_FOUND` |
| Unknown path | 404 Not Found | `ProblemDetail`, `code = NOT_FOUND` |
| Unsupported or missing `Content-Type` on `POST` | 415 Unsupported Media Type | `ProblemDetail`, `code = UNSUPPORTED_MEDIA_TYPE` |
| Unsupported HTTP method for a path | 405 Method Not Allowed | `ProblemDetail`, `code = METHOD_NOT_ALLOWED` |
| `Accept` header the service cannot satisfy | 406 Not Acceptable | `ProblemDetail`, `code = NOT_ACCEPTABLE` |
| Unexpected exception | 500 Internal Server Error | `ProblemDetail`, `code = INTERNAL_ERROR`, generic detail; the cause is logged, not returned |

Other framework errors are returned the same way, with `code` set to the name of the HTTP status (for example `NOT_FOUND`).

### API documentation

The `org.springdoc:springdoc-openapi-starter-webmvc-ui` dependency (2.8.17, the line for Spring Boot 3.5) generates an OpenAPI 3 document at `/v3/api-docs` and serves Swagger UI at `/swagger-ui.html` (redirects to `/swagger-ui/index.html`). `OpenApiConfig` sets the title, version, and description. The `@Tag`, `@Operation`, `@ApiResponse`, `@Parameter`, and request-body example annotations on `EnrollmentController` are documentation only: they do not change behavior, status mapping, or error handling. They list every status each endpoint can return, with `application/problem+json` and `ProblemDetail` for errors. Swagger UI is unauthenticated; see the README limitations.

Duplicate enroll requests return 200 with the existing state instead of an error, so a client can retry safely. A repeated drop returns 409 because the request cannot be applied to the current state.

## 8. Concurrency and persistence

- State lives in memory in `ConcurrentHashMap`-backed repositories and is lost on restart.
- `CourseEnrollmentService` keeps one `ReentrantLock` per offering ID in a `ConcurrentHashMap`. A lock is created only after the offering is found, so requests for unknown IDs do not grow the map.
- Every enroll, drop, and snapshot read runs inside `lock.lock(); try { ... } finally { lock.unlock(); }`. The check-then-act sequences (capacity check then enroll; drop then promote) are therefore atomic per offering.
- Under concurrent requests this prevents overselling seats, double enrollment, and promoting the same waitlisted learner twice.
- The lock is reentrant but not fair. FIFO order is the order in which requests acquire the lock, which is the order in which the service processes them.
- After each mutation the service calls `save` on the offering repository. This is a no-op for the in-memory store, where the aggregate is already the stored instance, but it keeps the repository contract ready for a real store.
- The promotion scan iterates over a copy of the waitlist and applies removals afterwards, so it cannot raise `ConcurrentModificationException`.

## 9. Assumptions and tradeoffs

- **Learners are known in advance.** Enrolling an unknown learner is a 404, not an implicit registration.
- **The prerequisite is a single completed course.** No grade thresholds, co-requisites, or multiple prerequisites.
- **Eligibility is checked at enroll time and at promotion time only.** A learner who loses the prerequisite while waitlisted stays in the queue until a promotion scan reaches them. An enrolled learner who loses it keeps their seat.
- **Drop does not require the learner to exist in the learner store.** Only membership in the offering matters, so a learner removed from the store can still be dropped.
- **Capacity is fixed.** Raising capacity at runtime (which would need its own promotion pass) is out of scope.
- **Capacity 0 is allowed.** Every eligible learner is waitlisted and nobody is ever promoted.
- **Single JVM.** The in-process lock does not coordinate multiple instances; that needs a database transaction or a distributed lock.
- **No notifications or audit trail.** A promoted or removed learner is reported only in the drop response.
