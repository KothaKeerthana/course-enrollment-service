# Learnings

Running log of what has been learned in this project. Updated after every interaction (see `CLAUDE.md`).

## Assignment requirements

- 2026-12-13: The assignment must be built entirely by AI.
- 2026-12-13: Project: one bounded course-registration slice for a single course offering: enroll, drop, and FIFO waitlist promotion. Not a full registration platform.
- 2026-12-13: Rules: a learner enrolls only once; when full, eligible learners join the waitlist once; a drop opens a seat and promotes the earliest eligible waitlisted learner; ineligible learners are never enrolled or promoted; invalid requests and duplicate drops return clear results without corrupting state.
- 2026-12-13: Must state the prerequisite and waitlist assumptions, including whether an ineligible learner at the front of the queue is skipped or stays waiting, and apply that policy consistently.
- 2026-12-13: Tests must cover available capacity, full capacity, duplicate requests, FIFO promotion, prerequisite failure, and invalid or repeated drops; add a focused concurrency test where practical.
- 2026-12-13: Deliverables: runnable code with focused tests; a proportionate design spec; an AI prompt and use record (prompts, response summaries, accepted/edited/rejected, files informed, verification evidence); setup and run instructions with test commands; a summary of limitations and follow-up risks.
- 2026-12-13: Out of scope: frontend, course catalog, payments, identity integrations, multi-term registration, deployment, a new database, a configurable policy engine.
- 2026-12-13: No starter project has been supplied so far, so the fallback applies: a small service or CLI prototype with an in-memory store.
- 2026-12-13: No credentials, secrets, or unnecessary sensitive data in prompts or the submitted prompt record.
- 2026-12-13: The whole project folder will be pushed to the user's GitHub, so everything in it must be fit to publish.
- 2026-12-14: The markdown instructions specify Java + Spring Boot 3.x + Maven (target Java 21, else 17), in-memory store, `ReentrantLock` per offering. The user earlier said the language would be decided after everything is shared, so confirm this stack before starting.
- 2026-12-14: Instructed package layout: `domain`/`model` (records and status enums), `service` (`CourseEnrollmentService`, `PrerequisiteChecker`), `repository` (in-memory, `ConcurrentHashMap`), `api`/`controller` (thin `@RestController` plus `@RestControllerAdvice` with structured errors: 400, 404, 409, 422).
- 2026-12-14: Endpoints suggested: `POST /api/offerings/{offeringId}/enrollments`, `DELETE /api/offerings/{offeringId}/enrollments/{learnerId}`, `GET /api/offerings/{offeringId}`.
- 2026-12-14: Invariants: `0 <= enrolled <= capacity`; a learner is in enrolled at most once, in the waitlist at most once, never both; waitlist keeps insertion order and duplicates never change position; enroll and drop (with promotion) are atomic under the lock.
- 2026-12-14: Dropping a waitlisted learner removes them from the waitlist only, with no promotion. Dropping an unknown or already-dropped learner is a clear no-op result.
- 2026-12-14: Eligibility can change while waitlisted. Pick one policy for an ineligible learner at promotion time (skip-and-retain or skip-and-remove) and apply it identically in code, tests, and `DESIGN_SPEC.md`.
- 2026-12-14: Ten test areas are required, including zero capacity, all-waitlisted-ineligible, repeated drops, concurrency (`ExecutorService` + `CountDownLatch`), and `MockMvc` controller tests.
- 2026-12-14: Verification: `mvn clean test` with 0 failures/errors/skipped, `mvn clean package` clean, self-audit against scope and `Course-Registration-Rubric-Score.md` if present.
- 2026-12-14: Docs: `DESIGN_SPEC.md` matching the code 1:1; `README.md` with overview, prerequisites, build/run/test commands, verified `curl` samples, and Limitations & Follow-Up Risks.
- 2026-12-14: The markdown instructions say not to generate or fabricate the AI prompt/use record because it is maintained separately. The assignment brief lists it as a deliverable, so confirm who produces it.
- 2026-12-14: The markdown instructions say to run end-to-end without stopping, but the user's own rule still holds: wait for "start".

## User preferences and ways of working

- 2026-12-13: Do not start building until all requirements are shared and the user has been cross-questioned on them.
- 2026-12-13: Every task uses the orchestration model in `CLAUDE.md`: Fable 5.2 or Opus 5.5 orchestrates, Sonnet 5.5 workers do standard work, Haiku 5.5 workers do small tasks at or under ~100K context.
- 2026-12-13: The user wants this log updated after every interaction with a summary of what was learned.

- 2026-12-13: The user installed the `feature-dev` plugin and started its workflow (discovery, exploration, clarifying questions, architecture, implementation, review, summary). Follow those phases for the assignment, with user approval before implementation.

- 2026-12-13: Strict sequence set by the user: (1) user gives project context, (2) user gives the instructions in markdown, (3) user says they have given everything, (4) ask a few questions if any, (5) only when the user says "start" begin planning and coding. No planning or coding before that.
- 2026-12-13: Once started, split the work across subagents: some build the code, others test it. Test after each piece of work, running tests in separate terminals.

## Decisions

- 2026-12-13: Learnings live in `LEARNINGS.md` at the project root and are imported into `CLAUDE.md` so they load every session.

- 2026-12-14: Waitlist policy chosen: skip-and-remove. An ineligible learner reached by the promotion scan is removed from the waitlist; the first eligible learner is promoted. Reason: it guarantees an open seat never sits behind a non-empty queue, and a learner who regains eligibility simply enrolls again.
- 2026-12-14: Prerequisite rule chosen: the learner must have completed the offering's single prerequisite course; evaluated live at enroll time and at promotion time.
- 2026-12-14: HTTP mapping chosen: 201 enrolled, 202 waitlisted, 200 for duplicate enroll (idempotent), 422 prerequisite not met, 409 drop of a learner who is not registered, 404 unknown offering or learner, 400 invalid input.
- 2026-12-14: `DESIGN_SPEC.md` is written first and used as the contract that build and test workers implement against.
- 2026-12-14: Spring Boot 3.5.16 (the instructions require Boot 3.x). Started on Java 17 because that was the only JDK installed.
- 2026-12-14: The user chose to target Java 25 (not 21) after installing JDK 25. Set `java.version` to 25 once the running test workers finish, then re-verify everything on JDK 25 with Maven 3.9.16.

## Environment and tools

- 2026-12-14: JDK 17 (Temurin) is installed; JDK 21 is not. Maven is not installed globally, so the project uses the Maven wrapper (`./mvnw`, Maven 3.10.3).
- 2026-12-14: The user later installed JDK 25 (`C:\Program Files\Java\jdk-25.0.5.1`) and Maven 3.9.16 (`C:\Program Files\maven\apache-maven-3.9.16`). A session started before the install still has the old PATH and `JAVA_HOME` (JDK 17); set `JAVA_HOME` and `PATH` explicitly in each command instead of restarting.
- 2026-12-14: Do not change `pom.xml` (for example the Java level) while workers are running Maven against it; wait for them to finish.
- 2026-12-14: Spring Initializr now only generates Spring Boot 4.x projects, so the Boot 3.5 `pom.xml` was written by hand.

- 2026-12-13: Working folder is `D:\repos\Keerthna-Assigment` on Windows 11; it started empty and is not a git repository.

- 2026-12-14: Spring Boot 3.5.16 builds and tests cleanly on JDK 25 with `java.version` 25.
- 2026-12-14: On JDK 21+, Mockito's runtime agent attach prints JVM warnings during tests. Setting the surefire `argLine` to `-XX:+EnableDynamicAgentLoading -Xshare:off` removes them.
- 2026-12-14: Maven's `-q` flag hides the test summary on success; run without it (or read `target/surefire-reports`) when the test counts are needed as evidence.
- 2026-12-14: Two workers can share one Maven `target` directory if neither uses `clean` and each runs only its own test classes with `-Dtest=...`.

- 2026-12-14: Extending `ResponseEntityExceptionHandler` makes Spring's own errors (404 unknown path, 405, 406, 415) come back as `ProblemDetail`; overriding `handleExceptionInternal` is the one place to add the `code` property to all of them.
- 2026-12-14: An `ApplicationRunner` runs after the embedded server starts accepting requests; seed data belongs in a `SmartInitializingSingleton` so it is loaded before that.
- 2026-12-14: Final verified state: 127 tests, 0 failures/errors/skipped on JDK 25 with Maven 3.9.16; `mvn clean package` succeeds. The only WARN lines are application log output from tests that deliberately trigger a 405 and failed startups.
- 2026-12-14: Work flow that worked: orchestrator writes the design spec as a contract, one Sonnet worker builds, two Sonnet workers test in parallel, a read-only reviewer audits, a Haiku worker writes the README, one Sonnet worker applies review fixes, orchestrator re-runs the suite.

- 2026-12-14: The user asked for Swagger UI, runnable API test cases, a full installation README, and the AI use record after the core slice was done. Added springdoc 2.8.17 (the 2.8.x line is for Spring Boot 3.5; 3.x is for Boot 4). Swagger UI is at `/swagger-ui.html`, the spec at `/v3/api-docs`.
- 2026-12-14: Final state after that round: 132 tests pass; `scripts/api-tests.sh` and `scripts/api-tests.ps1` run 22 cases (`TC-01` to `TC-22`, listed in `TEST_CASES.md`) against a freshly started app and exit 3 if the app is not in its fresh state.
- 2026-12-14: `AI_USE_RECORD.md` is written by the orchestrator from what actually happened in the session; it is never padded with invented prompts or results.
- 2026-12-14: In Git Bash, a string starting with `/` passed to a Windows program is rewritten as a path; this garbles `curl -w "/path ..."` format strings but not the request itself.

- 2026-12-14: The user wants the human's role stated at the top of `AI_USE_RECORD.md`. Added a "Human direction and review" section listing the decisions the user actually made. A statement that the user manually verified and ran the code in VS Code is added only after the user has done it and reported what they saw.

- 2026-12-14: README preference: minimal and readable for an assignment reviewer, neither long nor terse. What was implemented, how, file structure, setup steps, Swagger URL with screenshots, a few copy-paste `curl` commands. No long walkthroughs with pasted response bodies; detail belongs in `DESIGN_SPEC.md` and `TEST_CASES.md`.
- 2026-12-14: Swagger screenshots live in `docs/images/` and were taken with `playwright-core` driving the installed Edge (`channel: 'msedge'`, no browser download), installed in the temp folder, not the project. Crop to the request plus live response; a full expanded operation panel is far too tall.

- 2026-12-14: GitHub repo: `https://github.com/KothaKeerthana/course-enrollment-service.git` (remote `origin`, branch `main`). The user wants several sequential commits that follow the order of the work, not one big commit.
- 2026-12-14: The machine's global git identity is a different person, so commits here must use a repo-local `user.name` and `user.email` supplied by the user. Never commit with the global identity in this repo.

- 2026-12-14: Commits in this repo use the repo-local identity `Keerthana Kotha` (set with `git config --local`); the global identity is left unchanged. History is a sequence of small commits: setup, design spec, main code, service tests, HTTP tests, Swagger and API test cases, documentation.
- 2026-12-14: Shell scripts need `*.sh text eol=lf` in `.gitattributes`, otherwise a Windows checkout gives them CRLF line endings and bash cannot run them.

- 2026-12-14: Windows had another GitHub account's login saved, so the first push was refused with 403. Fix kept to this repo: put the account name in the remote URL (`https://KothaKeerthana@github.com/...`) so Git asks for that account's sign-in and leaves the other saved login alone. The sign-in is interactive, so the user runs the push.

- 2026-12-14: Swagger UI's "Failed to fetch" (it lists CORS and network failure as reasons) most often just means the service is not running while an old Swagger page is still open. Check that the port is listening first.
- 2026-12-14: The user ran the service and verified the three endpoints by hand in Swagger UI; this is recorded at the top of `AI_USE_RECORD.md`, worded to match exactly what the user reported.
- 2026-12-14: Pushes from this repo now work under the `KothaKeerthana` login; running the first push in a separate terminal window (`Start-Process pwsh`) let the browser sign-in appear.

- 2026-12-14: The assignment PDF was checked against the repo: all seven acceptance criteria and all five deliverables are covered. The PDF explicitly forbids a course catalog and a frontend and says to prioritize correctness and evidence of independent review "over feature count or extra infrastructure", so a catalog endpoint listing all courses was advised against.
- 2026-12-14: The PDF names a scorecard, `Course-Registration-Rubric-Score.md`, which has not been supplied; ask the user for it before any final self-audit.
- 2026-12-14: The Read tool cannot render PDFs on this machine (no `pdftoppm`); extract text with `pypdf` and `python -X utf8` instead.

- 2026-12-14: The user dropped the catalog API idea and wants everything kept inside the assignment's scope.
- 2026-12-14: Swagger is to be presented as API documentation only: its instructions and screenshots live in `SWAGGER.md`, and the README carries a short note explaining that no frontend was built and why Swagger is included.
- 2026-12-14: `AI_USE_RECORD.md` should also cover the working method and why it was chosen (lower token use, independent checking), the questions the user asked after the build, the problems met and their fixes, and features considered and rejected. State reasons, not unmeasured savings.
- 2026-12-14: The user wants nothing left uncommitted: after doc changes, commit and push.

## Open items



- 2026-12-14: The OS install commands in the README (winget, brew, SDKMAN, apt, choco) were not executed; the README says so.
- 2026-12-14: The folder is not a git repository yet and nothing has been committed or pushed; do that only when the user asks.

## Mistakes and fixes

- 2026-12-14: The first error handler only covered the service's own exceptions, so framework errors and unexpected exceptions returned Spring's default body without a `code`. Found by the independent review, not by the tests.
- 2026-12-14: A test claimed to prove the lock was released but retried on the same thread, which a reentrant lock would hide. Such checks must run from a different thread with a timeout.
- 2026-12-14: A concurrency test first assumed a waitlisted learner's drop always returns `REMOVED_FROM_WAITLIST`. Under contention another drop can promote that learner first, so the test now asserts exact final accounting instead of a fixed status split.
- 2026-12-14: An invariant helper used AssertJ `doesNotContainAnyElementsOf`, which throws on an empty list; replaced with `Collections.disjoint`.
