# Using the API from Swagger UI

Swagger UI is generated API documentation for this service. It is not a product frontend: it only lists the three REST endpoints and lets you send requests to them from a browser, as an alternative to `curl`.

## Open it

1. Start the service:

   ```
   mvn spring-boot:run
   ```

2. Open **http://localhost:8080/swagger-ui.html**

The raw OpenAPI document is at `http://localhost:8080/v3/api-docs`.

![Swagger UI showing the three endpoints](docs/images/swagger-overview.png)

## Send a request

1. Expand an endpoint.
2. Click **Try it out**.
3. Check the values. The offering ID `CS201` and an example learner are filled in already.
4. Click **Execute** and read the status code and body under **Server response**.

Enrolling `alice` returns `201` with status `ENROLLED`:

![Enrolling alice from Swagger UI](docs/images/swagger-enroll.png)

The `GET` endpoint shows the current state of the offering:

![Offering state after enrolling alice](docs/images/swagger-offering.png)

## A sequence to try

Start from a freshly started service. The offering `CS201` has 2 seats.

| Step | Request | Expected result |
| --- | --- | --- |
| 1 | `POST` enroll `alice` | `201`, `ENROLLED` |
| 2 | `POST` enroll `bob` | `201`, `ENROLLED` |
| 3 | `POST` enroll `carol` | `202`, `WAITLISTED`, position 1 |
| 4 | `POST` enroll `dave` | `202`, `WAITLISTED`, position 2 |
| 5 | `POST` enroll `erin` | `422`, `PREREQUISITE_NOT_MET` |
| 6 | `DELETE` drop `alice` | `200`, `DROPPED`, `carol` promoted |
| 7 | `GET` offering `CS201` | `bob` and `carol` enrolled, `dave` waitlisted |

The full list of 22 cases is in [TEST_CASES.md](TEST_CASES.md).

## If a request fails

| Message | Cause and fix |
| --- | --- |
| "Failed to fetch" (Swagger lists CORS and network failure as reasons) | The service is not running, usually because the page was left open from an earlier run. Start the service and refresh the page. |
| Results differ from the table above | The service already holds data from earlier requests. Restart it to reset. |

Swagger UI is not protected by a login. In production it would be disabled or put behind authentication.
