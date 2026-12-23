package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.adapters.in.web.InvalidFieldsException.FieldError;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The only place that builds an error answer (NFR9.9): RFC 9457 Problem Details made of fixed texts, field names and
 * the correlation ID. It never contains what was sent, the text of an exception or an answer of Ignav.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ProblemAdvice {

    static final String VALIDATION = "/problems/validation";
    static final String OFFER_UNAVAILABLE = "/problems/offer-unavailable";
    static final String PROVIDER_ERROR = "/problems/provider-error";
    private static final String NO_TYPE = "about:blank";

    private static final Logger log = LoggerFactory.getLogger(ProblemAdvice.class);

    @ExceptionHandler
    ResponseEntity<ProblemDetail> invalidFields(MethodArgumentNotValidException ex, HttpServletRequest request) {
        return invalid(
                ex.getBindingResult().getFieldErrors().stream()
                        .map(error -> new FieldError(
                                error.getField(),
                                error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage()))
                        .toList(),
                request);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> invalidFields(InvalidFieldsException ex, HttpServletRequest request) {
        return invalid(ex.errors(), request);
    }

    private static ResponseEntity<ProblemDetail> invalid(List<FieldError> errors, HttpServletRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.BAD_REQUEST, VALIDATION, "Invalid request", "One or more fields are invalid.", request);
        problem.setProperty("errors", errors);
        return answer(problem, HttpHeaders.EMPTY);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<ProblemDetail> unreadableBody(HttpServletRequest request) {
        return answer(
                problem(
                        HttpStatus.BAD_REQUEST,
                        VALIDATION,
                        "Invalid request",
                        "The request body cannot be read.",
                        request),
                HttpHeaders.EMPTY);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> offerUnavailable(OfferUnavailableException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.GONE, OFFER_UNAVAILABLE, "Offer unavailable", "Ignav no longer knows this offer.", request);
        return answerAfterCall(problem, ex.realCall());
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> providerError(ProviderErrorException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.BAD_GATEWAY, PROVIDER_ERROR, "Provider error", "Ignav failed or answered badly.", request);
        return answerAfterCall(problem, ex.realCall());
    }

    private static ResponseEntity<ProblemDetail> answerAfterCall(ProblemDetail problem, boolean realCall) {
        if (realCall) {
            problem.setProperty("realCall", true);
        }
        return answer(problem, HttpHeaders.EMPTY);
    }

    /** Every other error: the status Spring gives it, or 500, with no text of the exception. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> other(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse known && known.getStatusCode().is4xxClientError()) {
            HttpStatus status = HttpStatus.valueOf(known.getStatusCode().value());
            return answer(
                    problem(status, NO_TYPE, status.getReasonPhrase(), "The request cannot be handled.", request),
                    known.getHeaders());
        }
        log.error("Unexpected error", ex);
        return answer(
                problem(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        NO_TYPE,
                        "Internal error",
                        "The request could not be completed.",
                        request),
                HttpHeaders.EMPTY);
    }

    private static ProblemDetail problem(
            HttpStatus status, String type, String title, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(type));
        problem.setTitle(title);
        problem.setInstance(instance(request));
        String correlationId = MDC.get(CorrelationIdFilter.LOG_KEY);
        if (correlationId != null) {
            problem.setProperty("correlationId", correlationId);
        }
        return problem;
    }

    private static URI instance(HttpServletRequest request) {
        try {
            return new URI(request.getRequestURI());
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static ResponseEntity<ProblemDetail> answer(ProblemDetail problem, HttpHeaders headers) {
        return ResponseEntity.status(problem.getStatus())
                .headers(headers)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
