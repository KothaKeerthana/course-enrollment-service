# AI Prompt and Use Record

This record covers how AI was used to build the course-enrollment slice in this repository: the prompts given, what the AI produced, what was accepted, edited, or rejected, which files each step informed, and how the result was verified.

No credentials, secrets, or personal data were included in any prompt.

## Human direction and review

The human author directed the work and made the decisions below. Each one changed what the AI produced.

| Human input | Effect on the work |
| --- | --- |
| Set the working method: an orchestrator model delegating to worker models, with a learnings log kept up to date | `CLAUDE.md`, `LEARNINGS.md`; every later step followed it (section 3.1) |
| Required that no planning or coding start until all requirements were shared and an explicit "start" was given | The AI held off, then wrote the design spec before any code (section 3.2) |
| Supplied the assignment brief and the build instructions (stack, package layout, invariants, test areas) | Basis of `DESIGN_SPEC.md` and all code and tests |
| Required separate AI workers for building and for testing, with testing after each piece of work | Build, test, and review were done by different workers (sections 3.4 to 3.8) |
| Installed JDK 25 and Maven 3.9, and overruled the AI's proposal to target Java 21 in favor of Java 25 | `pom.xml` and `DESIGN_SPEC.md` changed; full suite re-run on JDK 25 (section 3.7) |
| Asked for Swagger UI, runnable API test cases, and a full installation guide after the core slice was complete | springdoc dependency, `TEST_CASES.md`, `scripts/`, rewritten `README.md` (section 3.11) |
| Asked for this record and for the human's role to be stated at the top | This file |

### Manual verification by the author

After the work was pushed, the author started the service locally with `mvn spring-boot:run` and exercised all three endpoints by hand in Swagger UI against the seeded offering `CS201`: enrolling learners (`POST`), reading the offering state (`GET`), and dropping a learner (`DELETE`). All three behaved as documented.

The author's first attempt returned "Failed to fetch" in Swagger UI. The cause was that the service was not running while a Swagger page from an earlier run was still open in the browser; after starting the service the same request succeeded. No code change was needed.

Author feedback during the work that led to changes: targeting Java 25 instead of Java 21, adding Swagger UI and runnable test cases, and shortening the README and adding screenshots (sections 3.7, 3.11, 3.12).

## 1. Tools and working method

| Item | Detail |
| --- | --- |
| Tool | Claude Code (command-line coding agent) |
| Orchestrator model | Claude Fable 5.2: read the requirements, made the design decisions, wrote the design spec, briefed the workers, reviewed their output, re-ran the builds |
| Worker models | Claude Sonnet 5.5 for implementation, tests, review, and fixes; Claude Haiku 5.5 for the first README |
| Human role | Supplied the assignment brief and the build instructions, chose the Java version, requested Swagger UI, runnable API test cases, and this record |

Method, as set in `CLAUDE.md`:

- The orchestrator delegates; workers do the bulk of the writing.
- The design spec is written first and used as the contract for every worker.
- The code is written by one worker and tested by different workers, who are told to report bugs instead of weakening a test or patching the code.
- A separate read-only reviewer audits code and tests after the tests pass.
- The orchestrator re-runs the full build itself before accepting a worker's report.

## 2. Summary of AI-assisted activities

| # | Activity | Model | Outcome | Main files |
| --- | --- | --- | --- | --- |
| 1 | Working rules for the agent | Fable 5.2 | Accepted | `CLAUDE.md`, `LEARNINGS.md` |
| 2 | Requirements analysis and design decisions | Fable 5.2 | Accepted with edits | `DESIGN_SPEC.md` |
| 3 | Project scaffold | Fable 5.2 | One suggestion rejected, rest accepted | `pom.xml`, Maven wrapper, `.gitignore` |
| 4 | Main code | Sonnet 5.5 | Accepted after review | `src/main/**` |
| 5 | Service and concurrency tests | Sonnet 5.5 | Accepted; two of the worker's own tests corrected | `src/test/**/service`, `src/test/**/domain` |
| 6 | HTTP tests | Sonnet 5.5 | Accepted | `src/test/**/api` |
| 7 | Java 25 migration | Fable 5.2 | Accepted; the AI's first proposal (target Java 21) rejected by the human | `pom.xml`, `DESIGN_SPEC.md` |
| 8 | Independent code review | Sonnet 5.5 | Most findings accepted, one rejected | (read-only) |
| 9 | Review fixes | Sonnet 5.5 | Accepted after re-verification | `src/main/**/api`, `service`, `config`, tests, docs |
| 10 | First README | Haiku 5.5 | Accepted, later rewritten in step 11 | `README.md` |
| 11 | Swagger UI, runnable API test cases, full README | Sonnet 5.5 | See section 3.11 | `pom.xml`, `src/main/**/api`, `config`, `scripts/`, `TEST_CASES.md`, `README.md` |

## 3. Detailed record

### 3.1 Working rules for the agent

**Prompt (human, summarized):** For any task, work as an orchestration model: Fable 5.2 or Opus 5.5 orchestrates, Sonnet 5.5 workers do the work, and Haiku 5.5 handles small tasks that need 100K context or less. Keep a learnings file and update it after every interaction.

**AI response:** Wrote `CLAUDE.md` with the role table and delegation rules, and `LEARNINGS.md` as a dated log imported into `CLAUDE.md`. The AI added two rules that were not requested: rerun a failed Haiku task on Sonnet, and leave the log unchanged when nothing new was learned.

**Decision:** Accepted, including the two additions.

**Verification:** The rules were followed in every later step (see the model column in section 2); `LEARNINGS.md` was updated throughout.

### 3.2 Requirements analysis and design decisions

**Prompts (human):**

1. The assignment brief: objective, problem statement, seven acceptance criteria, scope boundaries, and deliverables.
2. A build-instruction document specifying Java + Spring Boot 3.x + Maven, an in-memory store, `ReentrantLock` per offering, a package layout (`domain`, `service`, `repository`, `api`), suggested endpoints, four invariants, behavior rules for enroll and drop, a choice between skip-and-retain and skip-and-remove, ten test areas, and the verification steps.
3. "Start."

**AI response:** The orchestrator wrote `DESIGN_SPEC.md` before any code. Suggestions taken from the instructions and decisions the AI made on top of them:

| Topic | Source | Decision |
| --- | --- | --- |
| `ReentrantLock` per offering, `LinkedHashSet` for FIFO plus uniqueness, records and enums, thin controller with `@RestControllerAdvice` | Instructions | Accepted as given |
| Waitlist policy | Instructions offered two options | AI chose **skip-and-remove**. Reason recorded in the spec: it guarantees an open seat never sits behind a non-empty queue, and a learner who regains eligibility simply enrolls again |
| Extra invariant 5 ("waitlist non-empty implies full") | AI | Added, because it follows from the chosen policy and is cheap to assert in tests |
| Prerequisite rule | Brief says "state the rule" | AI chose: learner must have completed the offering's single prerequisite course, read live at enroll time and at promotion time |
| Duplicate enroll | Instructions listed 409 among the status codes | **Edited:** AI used 200 with the existing state for duplicate enrolls so retries are safe, and kept 409 for a drop that cannot be applied |
| Promotion scan order | AI | Compute the scan result before mutating anything, so a failing prerequisite check leaves the offering untouched |
| Unknown learner on enroll | AI | 404 instead of implicit registration |

**Decision:** Accepted with the edits above. The human did not ask for changes to these decisions.

**Files informed:** `DESIGN_SPEC.md`, and through it every source and test file.

**Verification:** Every decision is covered by a named test (for example `IneligibleAtPromotion`, `Duplicates`, `Atomicity` nested classes in `CourseEnrollmentServiceTest`), and the reviewer in 3.8 compared the code to the spec line by line.

### 3.3 Project scaffold

**Prompt:** From the instructions: detect the JDK and Maven; if no starter exists, scaffold a minimal Spring Boot 3.x + Maven project with web, validation, and test starters only.

**AI response and decisions:**

- `java -version` reported JDK 17; `mvn` was not installed. The AI added the Maven wrapper so the build did not depend on a local Maven. **Accepted.**
- The AI asked Spring Initializr for a project. It now offers only Spring Boot 4.x. **Rejected** as a source for `pom.xml`, because the instructions require Boot 3.x; the AI wrote the `pom.xml` by hand for Boot 3.5.16 (latest 3.5.x on Maven Central) and took only the wrapper scripts and `.gitignore` from the generated archive.

**Files informed:** `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/`, `.gitignore`, `.gitattributes`.

**Verification:** `./mvnw -v` ran; the first compile and all later builds succeeded.

### 3.4 Main code

**Prompt (orchestrator to Sonnet worker, summarized):** Read `DESIGN_SPEC.md`; it is the contract. Implement exactly the types, packages, signatures, check order, HTTP statuses and error codes it describes, under `src/main` only. One `ReentrantLock` per offering, created only after the offering is found, always released in `finally`. The promotion scan must compute its whole result over a copy of the waitlist before mutating. No tests, no docs, no extra dependencies, no dead code. Then compile, start the app, exercise a listed sequence of 14 `curl` calls, stop the app, and report raw results and any deviation from the spec.

**AI response:** 24 source files across `domain`, `service`, `repository`, `config`, `api`, plus `application.yml` with one seeded offering and five learners. The worker introduced one type not in the spec: a package-private `RejectedOutcomeException` so that `NOT_ELIGIBLE` (422) and `NOT_REGISTERED` (409) are rendered by the same handler as every other error.

**Decision:** Accepted after the orchestrator read `CourseEnrollmentService`, `CourseOffering`, the controller, and the handler. `RejectedOutcomeException` was accepted and later added to the spec.

**Verification:** Clean compile; 16 live HTTP calls returned the expected status and body (enroll, waitlist positions, duplicate, prerequisite failure, unknown learner and offering, blank and malformed input, drop with promotion, repeated drop, drop from waitlist).

### 3.5 Service and concurrency tests

**Prompt (orchestrator to a second Sonnet worker, summarized):** Independently verify the service against `DESIGN_SPEC.md`. Plain JUnit 5 + AssertJ, no Spring context. A helper must assert every invariant after each scenario. Ten scenario groups were listed, including capacity 0, all-waitlisted-ineligible, repeated drops, atomicity when the prerequisite check throws, lock release checked with a timeout, and four concurrency races using `ExecutorService` and a `CountDownLatch` start gun with exceptions propagated through `Future.get`. If a test fails because the production code is wrong, keep the test and report the bug; do not weaken the test or change the code.

**AI response:** Four test classes, 68 tests. No production bugs found.

**Decision:** Accepted. Two of the worker's own first-draft tests were wrong and were corrected by the worker before reporting:

- An invariant helper used AssertJ `doesNotContainAnyElementsOf`, which throws on an empty list. Replaced with `Collections.disjoint`.
- A mixed drop/enroll race assumed a waitlisted learner's drop always returns `REMOVED_FROM_WAITLIST`. Under contention another drop can promote that learner first, so the split is timing-dependent. The test now asserts exact final accounting instead.

**Verification:** The suite was run six times in a row with no failures (about 30 repetitions of each concurrency scenario).

### 3.6 HTTP tests

**Prompt (orchestrator to a third Sonnet worker, run in parallel with 3.5, summarized):** Verify the REST API against section 7 of the spec. A `@WebMvcTest` with the service mocked to check every outcome and exception mapping, validation, and JSON field names; a `@SpringBootTest` integration test against the seeded data covering the end-to-end flows, including promotion-time ineligibility by re-saving a waitlisted learner without the prerequisite; a context-load and seed-data test. Same rule: report bugs, do not weaken tests.

**AI response:** Three test classes, 41 tests. No production bugs or spec mismatches found.

**Decision:** Accepted.

**Verification:** All 41 passed; the orchestrator then ran the combined suite (109 tests at that point).

### 3.7 Java 25 migration

**Prompt (human):** JDK 25 and Maven 3.9 were installed mid-session; should we use them?

**AI response:** Proposed targeting Java 21 while building with JDK 25, since the instructions say to target Java 21 when available.

**Decision:** **Rejected by the human**, who chose to target Java 25. The AI set `java.version` to 25 after the running test workers had finished (changing the `pom.xml` during their runs would have broken their builds).

**AI-found follow-up:** On JDK 25 the test run printed JVM warnings about Mockito attaching its agent at runtime. The AI added a surefire `argLine` (`-XX:+EnableDynamicAgentLoading -Xshare:off`). **Accepted.**

**Files informed:** `pom.xml`, `DESIGN_SPEC.md`.

**Verification:** `mvn clean test` on JDK 25.0.5.1 with Maven 3.9.16: 109 tests, 0 failures, 0 errors, 0 skipped; `mvn clean package` succeeded with no warnings.

### 3.8 Independent code review

**Prompt (orchestrator to a read-only Sonnet reviewer, summarized):** All tests pass, so do not trust them; look for what they miss. Check the service for off-by-one capacity errors, invariant violations, lock leaks, races around the lookups done before the lock, `ConcurrentModificationException` in the scan, atomicity, and swallowed errors; check every mismatch between spec and code; check the API for unstructured errors and unexpected 500s; check scope, dead code, and test quality against the required scenarios. Report only high-confidence problems with file and line.

**AI response and decisions:**

| Finding | Decision |
| --- | --- |
| No critical problems; capacity checks, locking, scan, atomicity, and all five invariants hold on every traced path | Noted |
| Framework errors (415, 405, 406) and unexpected exceptions return Spring's default body without a `code`, contradicting spec section 7 | **Accepted** |
| No HTTP tests for those cases | **Accepted** |
| No test pins the order of the enroll checks | **Accepted** |
| Concurrency tests never include ineligible learners | **Accepted** |
| Validation message mentions a learner ID when only the offering ID was checked | **Accepted** |
| Seed data loads after the server starts accepting requests; missing configuration causes a `NullPointerException` | **Accepted** |
| A lock-release test retried on the same thread, which a reentrant lock would hide | **Accepted** |
| Unused import; inconsistent Mockito imports; spec wording lagging the code in two places | **Accepted** |
| `offerings.save(offering)` after in-place mutation is redundant for the in-memory store | **Rejected.** Kept so the service honors the repository contract if a real store replaces the in-memory one; the reason is now stated in the spec |
| `@AfterEach` invariant check duplicates explicit checks | **Rejected** as harmless |

**Verification:** The reviewer's claims about the error format were later confirmed with `curl` against the running app before and after the fix (3.9).

### 3.9 Review fixes

**Prompt (orchestrator to a Sonnet worker, summarized):** Apply the accepted findings. Make `GlobalExceptionHandler` extend `ResponseEntityExceptionHandler`, add `code` centrally, and add a final handler returning 500 `INTERNAL_ERROR` with a generic message while logging the cause. Per-argument blank messages. Seed before the server accepts requests and fail startup clearly on invalid configuration. Leave the `save` calls. Add the missing tests (415, 405, 500 without leaking the exception message, unknown path, check order, cross-thread lock release, a contention test with ineligible learners in the queue). Update the spec and README. Run the suite three times, build the package, and check the new error responses with `curl`.

**AI response:** Four production files and four test files changed, one test class added (`SeedDataLoaderTest`), docs updated. The suite grew from 109 to 127 tests. No bug was found in the enroll, drop, or promotion logic.

**Decision:** Accepted after the orchestrator re-read the handler and re-ran the builds itself.

**Verification (orchestrator's own run):**

```
mvn clean test     ->  Tests run: 127, Failures: 0, Errors: 0, Skipped: 0   BUILD SUCCESS
mvn clean package  ->  Tests run: 127, Failures: 0, Errors: 0, Skipped: 0   BUILD SUCCESS
```

Live checks by the worker: wrong content type returned 415 with `code` `UNSUPPORTED_MEDIA_TYPE`; `PUT` returned 405 with `METHOD_NOT_ALLOWED`; an unknown path returned 404 with `NOT_FOUND`; all as `application/problem+json`. `GET /api/offerings/CS201` returned 200 immediately after startup.

### 3.10 First README

**Prompt (orchestrator to a Haiku worker, summarized):** Write `README.md` and verify every command in it by running it: build, test, run, and an 11-step `curl` walkthrough with the real status codes and bodies pasted in. No machine-specific paths.

**AI response:** README with overview, rules, structure, prerequisites, commands, seed data, API tables, walkthrough, and limitations.

**Decision:** Accepted; replaced by the fuller guide in 3.11.

**Verification:** The worker ran `mvn clean test`, `mvn clean package`, and all 11 calls against the live app; every result matched.

### 3.11 Swagger UI, runnable API test cases, full README

**Prompt (human, summarized):** Draft the AI prompt and use record in a separate file. Write a README that explains installation and everything else. Add test cases that can be run by hand. Because this is a REST API, add Swagger UI so the endpoints can be triggered from it.

**Note on scope:** The original build instructions asked for the minimal web, validation, and test dependencies only. Swagger UI adds one dependency (`springdoc-openapi-starter-webmvc-ui`). It was added because the human explicitly asked for it after the core slice was complete; it is API documentation, not a product frontend.

**Prompt (orchestrator to a Sonnet worker, summarized):** Add exactly one dependency, the latest springdoc 2.8.x (the line for Spring Boot 3.5; not 3.x, which targets Boot 4). Document every endpoint, response status, and schema, with pre-filled examples so "Try it out" works against the seed data; no business logic changes. Add a test for `/v3/api-docs` and the UI. Write `TEST_CASES.md` as an ordered manual plan starting from a fresh app, plus a bash script and a PowerShell script that run the same cases, print PASS or FAIL per case, refuse to run when the app is not in its fresh state, and exit non-zero on failure. Rewrite the README as a full setup guide and mark any install command that was not executed. Keep `DESIGN_SPEC.md` in step with the code. Verify all of it against the running app.

**AI response:**

- `springdoc-openapi-starter-webmvc-ui` 2.8.17, `config/OpenApiConfig.java`, OpenAPI annotations on `EnrollmentController`, and `OpenApiDocumentationTest` (5 tests).
- `TEST_CASES.md` with 22 cases (`TC-01` to `TC-22`), `scripts/api-tests.sh`, and `scripts/api-tests.ps1`.
- `README.md` rewritten; `DESIGN_SPEC.md` updated.
- The worker considered restricting `GlobalExceptionHandler` to the controller package to keep it away from springdoc's endpoints and decided against it, because that would stop it formatting unknown-path 404s. The Swagger endpoints work with the handler unchanged.

**Decision:** Accepted after the orchestrator's own re-run. Two points were accepted as stated limitations instead of being worked around:

- The operating-system install commands in the README (winget, brew, SDKMAN, apt, choco) were not executed in this session; the README says so.
- Promotion-time ineligibility (skip-and-remove) cannot be triggered over HTTP, because there is no endpoint that changes a learner's completed courses and adding one would widen the scope. `TEST_CASES.md` says so and points to the automated tests that cover it.

**Verification (orchestrator's own run, JDK 25.0.5.1, Maven 3.9.16):**

```
mvn clean package                  ->  Tests run: 132, Failures: 0, Errors: 0, Skipped: 0   BUILD SUCCESS
java -jar target/course-enrollment-0.1.0.jar, then:
  GET /swagger-ui.html             ->  302
  GET /swagger-ui/index.html       ->  200
  GET /v3/api-docs                 ->  200
  bash scripts/api-tests.sh        ->  22 passed, 0 failed (exit 0)
```

Worker's runs: `scripts/api-tests.ps1` passed 22 of 22 under PowerShell 7 and Windows PowerShell 5.1 on a fresh app; a second run without a restart stopped with the "restart the app" message and exit code 3 in bash and both PowerShell versions.

### 3.12 Shorter README with Swagger screenshots

**Prompt (human, summarized):** The README is too long and has too many `curl` commands. Keep it minimal but complete: what was implemented, how, the file structure, setup steps, the Swagger URL with screenshots, and a few copy-paste `curl` commands.

**AI response:** The orchestrator captured three screenshots of the running Swagger UI with a headless browser (overview, an executed enroll returning 201, the offering state) into `docs/images/`, and rewrote `README.md` from 364 lines to 182: one overview, structure tree, three-step setup, run commands, Swagger section with the screenshots, two API tables, six `curl` commands, a test table, limitations, and troubleshooting. The long walkthrough with pasted response bodies and the per-system installation sections were removed; the detail remains in `DESIGN_SPEC.md` and `TEST_CASES.md`.

**Decision:** The first enroll screenshot was **rejected** by the orchestrator (it captured the whole expanded panel and was about 5,500 pixels tall) and retaken cropped to the request and the live response.

**Files informed:** `README.md`, `docs/images/*.png`.

**Verification:** The service was started on port 9090 with the README's port command and the six `curl` commands were run in order: 201, 201, 202, 422, 200 with `carol` promoted, and a final state of `bob` and `carol` enrolled with an empty waitlist. The screenshots were opened and checked.

## 4. What the AI got wrong, and how it was caught

| Problem | Caught by | Fix |
| --- | --- | --- |
| Framework errors and unexpected exceptions were returned without the structured `code` the spec promised | Independent AI review (3.8), not the tests | Handler extended and tests added (3.9) |
| Seed data loaded after the server began accepting requests | Independent AI review | Seeding moved into context startup |
| A lock-release test that could not fail (same-thread retry on a reentrant lock) | Independent AI review | Follow-up operation moved to another thread with a timeout |
| A concurrency test asserting a timing-dependent status split | The test worker's own runs, before it reported | Replaced with exact accounting assertions |
| Invariant helper that threw on an empty list | The test failing | Replaced with `Collections.disjoint` |
| AI proposed targeting Java 21 | Human | Target set to Java 25 |
| Spring Initializr output (Boot 4.x) did not meet the Boot 3.x requirement | Orchestrator checking the generated versions | `pom.xml` written by hand |

No defect was found in the core enroll, drop, or promotion logic at any stage.

## 5. Final verification evidence

| Check | Result |
| --- | --- |
| `mvn clean test` | 132 tests, 0 failures, 0 errors, 0 skipped |
| `mvn clean package` | `BUILD SUCCESS`, `target/course-enrollment-0.1.0.jar` |
| Concurrency tests | Each scenario repeated 5 times per run; suite run repeatedly with no failures |
| API test scripts against a fresh app | 22 of 22 pass in bash, PowerShell 7, and Windows PowerShell 5.1 |
| Swagger UI and OpenAPI document | Reachable in the running app; covered by `OpenApiDocumentationTest` |
| README `curl` walkthrough | Re-run against the packaged jar; outputs match |

Not verified: the operating-system install commands in the README, and the Maven wrapper as the build tool for the final results (the wrapper was used for the early builds on JDK 17; the final results come from the installed Maven 3.9.16).
