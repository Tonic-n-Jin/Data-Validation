package com.merck.protocol.service;

import com.merck.protocol.core.MalformedInputException;
import com.merck.protocol.core.ProtocolValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error leaves as RFC 7807 application/problem+json. The superclass already covers Spring MVC's
 * own exceptions (415 wrong content type, 400 missing body/part, 413 upload too large, ...).
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(MalformedInputException.class)
    ProblemDetail malformed(MalformedInputException e) {
        log.info("Rejected malformed input: {}", e.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "Malformed input", e.getMessage());
    }

    @ExceptionHandler(ProtocolValidationException.class)
    ProblemDetail invalid(ProtocolValidationException e) {
        log.info("Rejected invalid protocol data: {}", e.getViolations());
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid protocol data",
                e.getViolations().size() + " rule violation(s); see 'errors'");
        problem.setProperty("errors", e.getViolations());
        return problem;
    }

    /** Base ProtocolConversionException and anything unexpected: log it, never leak internals to the caller. */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e) {
        log.error("Protocol conversion failed", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Conversion failed", "An unexpected error occurred");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
