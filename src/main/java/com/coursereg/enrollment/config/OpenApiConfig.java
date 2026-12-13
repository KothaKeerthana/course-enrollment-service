package com.coursereg.enrollment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadata for the generated OpenAPI document and Swagger UI. Documentation only; no behavior. */
@Configuration
public class OpenApiConfig {

    private static final String DESCRIPTION = """
            Enrollment, drop, and FIFO waitlist promotion for one course offering. State is in memory \
            and is lost when the application restarts.

            **Seed data.** Offering `CS201` (Data Structures) has capacity 2 and prerequisite `CS101`. \
            Learners `alice`, `bob`, `carol` and `dave` have completed CS101 and are eligible. \
            Learner `erin` has not and is not eligible.

            **Waitlist policy: skip-and-remove.** When a drop frees a seat, the waitlist is scanned \
            from the front. An ineligible learner is removed from the waitlist and the scan continues. \
            The first eligible learner is promoted.

            Errors are returned as `application/problem+json` with an extra `code` property.""";

    @Bean
    public OpenAPI courseEnrollmentOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Course Enrollment API")
                .version("0.1.0")
                .description(DESCRIPTION));
    }
}
