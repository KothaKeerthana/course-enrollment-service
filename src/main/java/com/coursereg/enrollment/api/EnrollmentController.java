package com.coursereg.enrollment.api;

import com.coursereg.enrollment.domain.DropOutcome;
import com.coursereg.enrollment.domain.DropStatus;
import com.coursereg.enrollment.domain.EnrollmentOutcome;
import com.coursereg.enrollment.domain.OfferingSnapshot;
import com.coursereg.enrollment.service.CourseEnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/offerings/{offeringId}")
@Tag(name = "Enrollment", description = "Enroll, drop, and inspect one course offering")
public class EnrollmentController {

    private static final String PROBLEM = "application/problem+json";

    private final CourseEnrollmentService service;

    public EnrollmentController(CourseEnrollmentService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Get the current state of an offering",
            description = "Returns capacity, seats available, enrolled learners and the waitlist in order.")
    @ApiResponse(responseCode = "200", description = "Current offering state",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = OfferingSnapshot.class)))
    @ApiResponse(responseCode = "404", description = "Unknown offering (code OFFERING_NOT_FOUND)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    public OfferingSnapshot getOffering(
            @Parameter(description = "Offering ID", example = "CS201") @PathVariable String offeringId) {
        return service.getOffering(offeringId);
    }

    @PostMapping("/enrollments")
    @Operation(summary = "Enroll a learner",
            description = "Enrolls the learner if a seat is free, otherwise adds them to the end of the waitlist. "
                    + "Repeating the request returns the existing state.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = EnrollRequest.class),
                    examples = @ExampleObject(name = "alice", value = "{\"learnerId\":\"alice\"}")))
    @ApiResponse(responseCode = "201", description = "ENROLLED: the learner holds a seat",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = EnrollmentOutcome.class)))
    @ApiResponse(responseCode = "202", description = "WAITLISTED: the offering is full; waitlistPosition is set",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = EnrollmentOutcome.class)))
    @ApiResponse(responseCode = "200",
            description = "ALREADY_ENROLLED or ALREADY_WAITLISTED: nothing changed (idempotent repeat)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = EnrollmentOutcome.class)))
    @ApiResponse(responseCode = "400", description = "Blank or missing learnerId, or malformed JSON (code INVALID_REQUEST)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Unknown offering or learner (OFFERING_NOT_FOUND, LEARNER_NOT_FOUND)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = "Content-Type is not application/json (code UNSUPPORTED_MEDIA_TYPE)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Prerequisite not met (code PREREQUISITE_NOT_MET)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    public ResponseEntity<EnrollmentOutcome> enroll(
            @Parameter(description = "Offering ID", example = "CS201") @PathVariable String offeringId,
            @Valid @RequestBody EnrollRequest request) {
        EnrollmentOutcome outcome = service.enroll(offeringId, request.learnerId());
        HttpStatus status = switch (outcome.status()) {
            case ENROLLED -> HttpStatus.CREATED;
            case WAITLISTED -> HttpStatus.ACCEPTED;
            case ALREADY_ENROLLED, ALREADY_WAITLISTED -> HttpStatus.OK;
            case NOT_ELIGIBLE -> throw new RejectedOutcomeException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "PREREQUISITE_NOT_MET", outcome.message());
        };
        return ResponseEntity.status(status).body(outcome);
    }

    @DeleteMapping("/enrollments/{learnerId}")
    @Operation(summary = "Drop a learner",
            description = "Removes an enrolled learner and promotes the earliest eligible waitlisted learner "
                    + "(skip-and-remove), or removes a waitlisted learner without promotion.")
    @ApiResponse(responseCode = "200", description = "DROPPED or REMOVED_FROM_WAITLIST",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DropOutcome.class)))
    @ApiResponse(responseCode = "400", description = "Blank offering or learner ID (code INVALID_REQUEST)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Unknown offering (code OFFERING_NOT_FOUND)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Learner is neither enrolled nor waitlisted (code NOT_REGISTERED)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class)))
    public DropOutcome drop(
            @Parameter(description = "Offering ID", example = "CS201") @PathVariable String offeringId,
            @Parameter(description = "Learner ID", example = "alice") @PathVariable String learnerId) {
        DropOutcome outcome = service.drop(offeringId, learnerId);
        if (outcome.status() == DropStatus.NOT_REGISTERED) {
            throw new RejectedOutcomeException(HttpStatus.CONFLICT, "NOT_REGISTERED", outcome.message());
        }
        return outcome;
    }
}
