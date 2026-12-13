package com.coursereg.enrollment.api;

import com.coursereg.enrollment.service.InvalidRequestException;
import com.coursereg.enrollment.service.LearnerNotFoundException;
import com.coursereg.enrollment.service.OfferingNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Renders every error as a {@link ProblemDetail} carrying a machine-readable {@code code} property.
 * Framework errors that are not mapped explicitly get the name of their {@link HttpStatus} as code.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String INVALID_REQUEST = "INVALID_REQUEST";

    @ExceptionHandler(RejectedOutcomeException.class)
    ProblemDetail handleRejected(RejectedOutcomeException e) {
        return problem(e.status(), e.code(), e.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail handleInvalid(InvalidRequestException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, e.getMessage());
    }

    @ExceptionHandler(OfferingNotFoundException.class)
    ProblemDetail handleOfferingNotFound(OfferingNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "OFFERING_NOT_FOUND", e.getMessage());
    }

    @ExceptionHandler(LearnerNotFoundException.class)
    ProblemDetail handleLearnerNotFound(LearnerNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "LEARNER_NOT_FOUND", e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception e) {
        log.error("Unhandled exception", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(e, problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST,
                "learnerId must not be blank"), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(e, problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST,
                "Request body is missing or malformed"), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(e, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", HttpStatus.valueOf(problem.getStatus()).name());
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return problem;
    }
}
