package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.NoProviderAvailableException;
import com.skyroute.search.application.OfferGoneException;
import com.skyroute.search.application.OfferNotFoundException;
import com.skyroute.search.application.ProviderPausedException;
import com.skyroute.search.application.StoreUnavailableException;
import com.skyroute.search.domain.InvalidRequestException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URISyntaxException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * The only place that builds an error answer (NFR9.7): RFC 9457 Problem Details made of fixed texts, field names and
 * the correlation ID. It never contains what the client sent nor the text of an exception.
 */
@RestControllerAdvice
public class ProblemAdvice {

    static final String VALIDATION = "/problems/validation";
    static final String NOT_FOUND = "/problems/not-found";
    static final String OFFER_UNAVAILABLE = "/problems/offer-unavailable";
    static final String PAYLOAD_TOO_LARGE = "/problems/payload-too-large";
    static final String NO_PROVIDER_AVAILABLE = "/problems/no-provider-available";
    static final String PROVIDER_PAUSED = "/problems/provider-paused";
    static final String SERVICE_UNAVAILABLE = "/problems/service-unavailable";
    private static final String NO_TYPE = "about:blank";

    private static final Logger log = LoggerFactory.getLogger(ProblemAdvice.class);

    @ExceptionHandler
    ResponseEntity<ProblemDetail> invalidFields(InvalidRequestException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.BAD_REQUEST, VALIDATION, "Invalid request", "One or more fields are invalid.", request);
        problem.setProperty("errors", ex.errors());
        return answer(problem);
    }

    @ExceptionHandler({
        UnreadableBodyException.class,
        HttpMessageNotReadableException.class,
        HttpMediaTypeNotSupportedException.class
    })
    ResponseEntity<ProblemDetail> unreadableBody(HttpServletRequest request) {
        return answer(problem(
                HttpStatus.BAD_REQUEST,
                VALIDATION,
                "Invalid request",
                "The request body must be a JSON object.",
                request));
    }

    @ExceptionHandler({OfferNotFoundException.class, NoResourceFoundException.class})
    ResponseEntity<ProblemDetail> notFound(HttpServletRequest request) {
        return answer(problem(HttpStatus.NOT_FOUND, NOT_FOUND, "Not found", "There is nothing here.", request));
    }

    @ExceptionHandler(OfferGoneException.class)
    ResponseEntity<ProblemDetail> offerGone(HttpServletRequest request) {
        return answer(problem(
                HttpStatus.GONE,
                OFFER_UNAVAILABLE,
                "Offer unavailable",
                "This offer is no longer available. Search again to see current offers.",
                request));
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    ResponseEntity<ProblemDetail> payloadTooLarge(HttpServletRequest request) {
        return answer(problem(
                HttpStatus.CONTENT_TOO_LARGE,
                PAYLOAD_TOO_LARGE,
                "Payload too large",
                "The request body is over 16 KB.",
                request));
    }

    /** A search also says what kind it was, as in its {@code 200}; the other routes have nothing to say. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> noProvider(NoProviderAvailableException ex, HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        ex.summary().ifPresent(summary -> headers.set(SearchController.SUMMARY_HEADER, summary.text()));
        return answer(
                problem(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        NO_PROVIDER_AVAILABLE,
                        "No provider available",
                        "No flight provider answered. Try again in a moment.",
                        request),
                headers);
    }

    @ExceptionHandler(ProviderPausedException.class)
    ResponseEntity<ProblemDetail> providerPaused(HttpServletRequest request) {
        return answer(problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                PROVIDER_PAUSED,
                "Provider paused",
                "The provider of this offer reached its usage limit for now.",
                request));
    }

    @ExceptionHandler(StoreUnavailableException.class)
    ResponseEntity<ProblemDetail> storeUnavailable(HttpServletRequest request) {
        return answer(problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                SERVICE_UNAVAILABLE,
                "Service unavailable",
                "The service cannot answer now. Try again in a moment.",
                request));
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
        return answer(problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                NO_TYPE,
                "Internal error",
                "The request could not be completed.",
                request));
    }

    private static ProblemDetail problem(
            HttpStatusCode status, String type, String title, String detail, HttpServletRequest request) {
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

    /** The path of the request, but without what follows {@code /offers}: an offer ID is never repeated. */
    private static URI instance(HttpServletRequest request) {
        try {
            return new URI(OfferPath.hideId(request.getRequestURI(), OfferPath.COLLECTION));
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static ResponseEntity<ProblemDetail> answer(ProblemDetail problem) {
        return answer(problem, HttpHeaders.EMPTY);
    }

    private static ResponseEntity<ProblemDetail> answer(ProblemDetail problem, HttpHeaders headers) {
        return ResponseEntity.status(problem.getStatus())
                .headers(headers)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
