# Course Enrollment Service

A small REST service that handles enrollment, dropping, and FIFO waitlist promotion for one course offering. It is built with Java 25, Spring Boot 3.5, and Maven, and keeps its data in memory.

It is one bounded slice of course registration, not a full platform: there is no catalog, payment, login, or database.

## What it does

- **Enroll:** a learner gets a seat if one is free and they meet the prerequisite. A learner can enroll only once.
- **Waitlist:** when the offering is full, eligible learners join a first-in, first-out waitlist, once each.
- **Drop:** dropping an enrolled learner frees a seat and promotes the earliest eligible learner from the waitlist.
- **Prerequisite rule:** a learner is eligible only if they have completed the offering's prerequisite course. Ineligible learners are never enrolled, waitlisted, or promoted.
- **Waitlist policy (skip-and-remove):** if a waitlisted learner is no longer eligible when a seat opens, they are removed from the waitlist and the next eligible learner is promoted. If nobody is eligible, the seat stays open.
- **Safe under repeats and concurrency:** duplicate requests and repeated drops change nothing, and each offering is guarded by a lock so seats cannot be oversold.

The design, invariants, and tradeoffs are in [DESIGN_SPEC.md](DESIGN_SPEC.md).

## Project structure

```
├── pom.xml                      Maven build (Spring Boot 3.5.16, Java 25)
├── src/main/java/com/coursereg/enrollment
│   ├── api/                     REST controller, request body, error handler
│   ├── service/                 Enrollment logic, locking, prerequisite rule
│   ├── domain/                  Course offering, learner, result types
│   ├── repository/              In-memory stores
│   └── config/                  Seed data loader, Swagger configuration
├── src/main/resources/application.yml   Seed offering and learners
├── src/test/java/...            132 automated tests (unit, HTTP, concurrency)
├── scripts/                     API test scripts (PowerShell and bash)
├── docs/images/                 Swagger UI screenshots
├── DESIGN_SPEC.md               Design specification
├── TEST_CASES.md                22 manual test cases
└── AI_USE_RECORD.md             AI prompt and use record
```

## Setup

You need **JDK 25**. Maven 3.9+ is optional, because a Maven wrapper is included.

1. Install JDK 25 from [adoptium.net](https://adoptium.net/), or with a package manager:

   | System | Command |
   | --- | --- |
   | Windows | `winget install EclipseAdoptium.Temurin.25.JDK` |
   | macOS | `brew install --cask temurin@25` |
   | Linux | `sdk install java 25-tem` (SDKMAN) |

2. Open a new terminal and check the version:

   ```
   java -version
   ```

   It should report version 25.

3. Get the code and go to its folder:

   ```
   git clone https://github.com/KothaKeerthana/course-enrollment-service.git
   cd course-enrollment-service
   ```

The package-manager commands above are the usual ones for each system; they were not run as part of this project. If you have no Maven installed, replace `mvn` with `./mvnw` (macOS, Linux, Git Bash) or `mvnw.cmd` (Windows) in the commands below.

## Run

```
mvn clean test          # run all 132 tests
mvn spring-boot:run     # start the service on http://localhost:8080
```

Expected test result:

```
Tests run: 132, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

To use another port: `mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=9090`

The service starts with this data, set in `application.yml`:

| Item | Value |
| --- | --- |
| Offering | `CS201` "Data Structures", capacity 2, prerequisite `CS101` |
| Eligible learners | `alice`, `bob`, `carol`, `dave` (completed `CS101`) |
| Ineligible learner | `erin` (has not completed `CS101`) |

Data is held in memory. Restart the service to reset it.

## Try it with Swagger UI

Swagger UI is included so the API can be explored and called from a browser, with no extra tools. With the service running, open:

**http://localhost:8080/swagger-ui.html**

![Swagger UI showing the three endpoints](docs/images/swagger-overview.png)

To call an endpoint, expand it, click **Try it out**, then **Execute**. The offering ID and an example learner are filled in already. Enrolling `alice` returns `201` with status `ENROLLED`:

![Enrolling alice from Swagger UI](docs/images/swagger-enroll.png)

The `GET` endpoint shows the current state of the offering:

![Offering state after enrolling alice](docs/images/swagger-offering.png)

A good sequence to try: enroll `alice` and `bob` (seats), enroll `carol` and `dave` (waitlist), enroll `erin` (rejected), then drop `alice` and see `carol` promoted.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/offerings/{offeringId}/enrollments` | Enroll a learner. Body: `{"learnerId": "alice"}` |
| `DELETE` | `/api/offerings/{offeringId}/enrollments/{learnerId}` | Drop a learner |
| `GET` | `/api/offerings/{offeringId}` | Show enrolled learners and the waitlist |

| Result | HTTP status |
| --- | --- |
| Enrolled | 201 |
| Added to the waitlist | 202 |
| Already enrolled or already waitlisted | 200 |
| Dropped, or removed from the waitlist | 200 |
| Prerequisite not met | 422 |
| Drop of a learner who is not enrolled or waitlisted | 409 |
| Unknown offering or learner | 404 |
| Blank learner ID or malformed JSON | 400 |

Errors are returned as `application/problem+json` with a `code` field, for example `PREREQUISITE_NOT_MET`. The full list is in [DESIGN_SPEC.md](DESIGN_SPEC.md).

### curl examples

Run these in order against a freshly started service. They work in bash and Git Bash; in Windows PowerShell, use `curl.exe` and write the body as `'{\"learnerId\":\"alice\"}'`.

```bash
# Enroll alice and bob: 201 ENROLLED
curl -i -X POST http://localhost:8080/api/offerings/CS201/enrollments -H "Content-Type: application/json" -d '{"learnerId":"alice"}'
curl -i -X POST http://localhost:8080/api/offerings/CS201/enrollments -H "Content-Type: application/json" -d '{"learnerId":"bob"}'

# The offering is full, so carol is waitlisted: 202 WAITLISTED, position 1
curl -i -X POST http://localhost:8080/api/offerings/CS201/enrollments -H "Content-Type: application/json" -d '{"learnerId":"carol"}'

# erin has not completed CS101: 422 PREREQUISITE_NOT_MET
curl -i -X POST http://localhost:8080/api/offerings/CS201/enrollments -H "Content-Type: application/json" -d '{"learnerId":"erin"}'

# Drop alice: 200 DROPPED, and carol is promoted
curl -i -X DELETE http://localhost:8080/api/offerings/CS201/enrollments/alice

# Current state: bob and carol enrolled, waitlist empty
curl -i http://localhost:8080/api/offerings/CS201
```

## Tests

There are three ways to test the service.

| Way | Command | What it covers |
| --- | --- | --- |
| Automated suite | `mvn clean test` | 132 JUnit tests: capacity, FIFO order, duplicates, promotion, prerequisite failure, invalid and repeated drops, concurrency races, HTTP status codes |
| API script, Windows | `powershell -ExecutionPolicy Bypass -File scripts\api-tests.ps1` | 22 cases against the running service, one PASS or FAIL line each |
| API script, bash | `bash scripts/api-tests.sh` | The same 22 cases |
| By hand | Follow [TEST_CASES.md](TEST_CASES.md) in Swagger UI | The same 22 cases, step by step |

The scripts and the manual cases need a freshly started service. The scripts stop with a message if the service already holds data.

## Limitations

- Data is in memory and is lost on restart.
- The lock works inside one running instance. Running several instances would need a database transaction or a distributed lock.
- Eligibility is checked when a learner enrolls and when they are considered for promotion, not in between. An enrolled learner who later loses the prerequisite keeps their seat.
- A learner removed from the waitlist as ineligible loses their position and must enroll again. Nobody is notified of a promotion or removal.
- Capacity is fixed at startup, and learners can only be added through `application.yml`.
- There is no authentication, so any caller can enroll or drop any learner, and Swagger UI is open. Both would need protecting in production.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| `mvn` is not recognized | Open a new terminal after installing Maven, or use `./mvnw` or `mvnw.cmd` |
| "release version 25 not supported" | `java -version` is not 25; install JDK 25 and set `JAVA_HOME` to it |
| Port 8080 is in use | Stop the other program, or start on another port (see Run) |
| A test script says the service is not in its fresh state | Restart the service and run the script again |
