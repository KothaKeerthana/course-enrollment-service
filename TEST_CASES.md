# Test cases

An ordered manual test plan for the REST API, `TC-01` to `TC-22`. The scripts in `scripts/` run exactly this sequence.

## Read this first

- The state is in memory and there is **no reset endpoint**. The cases depend on each other, so they must run in order against a **freshly started app**. **Restart the app to reset** (stop it, start it again).
- Seed data: offering `CS201`, capacity 2, prerequisite `CS101`. Learners `alice`, `bob`, `carol`, `dave` are eligible. `erin` is not. `zed` does not exist.
- Base URL: `http://localhost:8080`. Paths below are relative to it. `OFFERING` = `/api/offerings/CS201`.

## Three ways to run them

1. **Swagger UI, by hand.** Start the app (`mvn spring-boot:run`), open `http://localhost:8080/swagger-ui.html`, expand an operation, click "Try it out", fill the parameters and body from the table, click "Execute", and compare the response code and body with the expected columns. Case TC-13 cannot be sent from Swagger UI (it always sends JSON); use curl for it.
2. **Scripts.** With the app freshly started:
   - Git Bash, macOS, Linux: `bash scripts/api-tests.sh` (optional argument: base URL).
   - Windows PowerShell or PowerShell 7: `powershell -NoProfile -ExecutionPolicy Bypass -File scripts\api-tests.ps1` (optional: `-BaseUrl http://localhost:9090`).

   Each prints one `PASS`/`FAIL` line per case and a final `N passed, M failed`, and exits non-zero on any failure. If the offering is not fresh, they print a "restart the app" message and exit non-zero without running anything.
3. **Automated JUnit suite.** `mvn clean test` (no running app needed; it starts its own context).

Promotion-time ineligibility (the skip-and-remove policy: a waitlisted learner who lost the prerequisite is removed and skipped when a seat opens) cannot be triggered over HTTP, because no endpoint changes a learner's completed courses. It is covered by the automated tests: `CourseEnrollmentServiceTest` (nested class `IneligibleAtPromotion`, plus `Atomicity`), `EnrollmentApiIntegrationTest`, and `CourseEnrollmentServiceConcurrencyTest`.

## Cases

Every POST sends `Content-Type: application/json`. Errors are `application/problem+json` with a `code` field.

| ID | Purpose | Request | Expected status | Expected key fields |
| --- | --- | --- | --- | --- |
| TC-01 | Get the fresh offering | `GET OFFERING` | 200 | `capacity` 2, `enrolledCount` 0, `seatsAvailable` 2, `enrolledLearnerIds` `[]`, `waitlistedLearnerIds` `[]` |
| TC-02 | Enroll with a seat free | `POST OFFERING/enrollments` `{"learnerId":"alice"}` | 201 | `status` ENROLLED, `waitlistPosition` null |
| TC-03 | Enroll to exact capacity | `POST OFFERING/enrollments` `{"learnerId":"bob"}` | 201 | `status` ENROLLED |
| TC-04 | Full: first waitlisted | `POST OFFERING/enrollments` `{"learnerId":"carol"}` | 202 | `status` WAITLISTED, `waitlistPosition` 1 |
| TC-05 | Full: second waitlisted | `POST OFFERING/enrollments` `{"learnerId":"dave"}` | 202 | `status` WAITLISTED, `waitlistPosition` 2 |
| TC-06 | Duplicate enroll, enrolled learner | `POST OFFERING/enrollments` `{"learnerId":"alice"}` | 200 | `status` ALREADY_ENROLLED |
| TC-07 | Duplicate enroll, waitlisted learner | `POST OFFERING/enrollments` `{"learnerId":"carol"}` | 200 | `status` ALREADY_WAITLISTED, `waitlistPosition` 1 (unchanged) |
| TC-08 | Prerequisite failure while full | `POST OFFERING/enrollments` `{"learnerId":"erin"}` | 422 | `code` PREREQUISITE_NOT_MET; erin is not waitlisted |
| TC-09 | Unknown learner | `POST OFFERING/enrollments` `{"learnerId":"zed"}` | 404 | `code` LEARNER_NOT_FOUND |
| TC-10 | Unknown offering | `POST /api/offerings/CS999/enrollments` `{"learnerId":"alice"}` | 404 | `code` OFFERING_NOT_FOUND |
| TC-11 | Blank learnerId | `POST OFFERING/enrollments` `{"learnerId":""}` | 400 | `code` INVALID_REQUEST |
| TC-12 | Malformed JSON | `POST OFFERING/enrollments` body `{"learnerId":` | 400 | `code` INVALID_REQUEST |
| TC-13 | Wrong content type (curl only) | `POST OFFERING/enrollments`, `Content-Type: text/plain`, body `learnerId=alice` | 415 | `code` UNSUPPORTED_MEDIA_TYPE |
| TC-14 | Drop enrolled learner, FIFO promotion | `DELETE OFFERING/enrollments/alice` | 200 | `status` DROPPED, `promotedLearnerId` carol (earliest waitlisted), `removedIneligibleLearnerIds` `[]` |
| TC-15 | Repeated drop | `DELETE OFFERING/enrollments/alice` | 409 | `code` NOT_REGISTERED |
| TC-16 | No second promotion | `GET OFFERING` | 200 | `enrolledCount` 2, `enrolledLearnerIds` `[bob, carol]`, `waitlistedLearnerIds` `[dave]` |
| TC-17 | Drop a waitlisted learner | `DELETE OFFERING/enrollments/dave` | 200 | `status` REMOVED_FROM_WAITLIST, `promotedLearnerId` null |
| TC-18 | Drop a never-registered learner | `DELETE OFFERING/enrollments/erin` | 409 | `code` NOT_REGISTERED |
| TC-19 | Drop with empty waitlist frees a seat | `DELETE OFFERING/enrollments/bob` | 200 | `status` DROPPED, `promotedLearnerId` null |
| TC-20 | Prerequisite failure with a seat free | `POST OFFERING/enrollments` `{"learnerId":"erin"}` | 422 | `code` PREREQUISITE_NOT_MET |
| TC-21 | Freed seat is reusable | `POST OFFERING/enrollments` `{"learnerId":"alice"}` | 201 | `status` ENROLLED |
| TC-22 | Final state check | `GET OFFERING` | 200 | `enrolledCount` 2, `seatsAvailable` 0, `enrolledLearnerIds` `[carol, alice]`, `waitlistedLearnerIds` `[]` |

### curl for the one case Swagger UI cannot send (TC-13)

```
curl -s -w "\n%{http_code}\n" -H "Content-Type: text/plain" -d "learnerId=alice" http://localhost:8080/api/offerings/CS201/enrollments
```

In Windows PowerShell use `curl.exe` instead of `curl`.
