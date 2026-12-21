package com.skyroute.gateway.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** How the gateway tells a slow downstream from an unreachable one. */
class GatewayProblemHandlerTest {

    @Test
    void routeTimeoutIsAnUpstreamTimeout() {
        ResponseStatusException routeTimeout =
                new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Response took longer", new TimeoutException());

        assertThat(GatewayProblemHandler.classify(routeTimeout))
                .contains(GatewayProblemHandler.Problem.UPSTREAM_TIMEOUT);
    }

    @Test
    void refusedOrUnresolvableConnectionIsServiceUnavailable() {
        assertThat(GatewayProblemHandler.classify(new RuntimeException(new ConnectException("refused"))))
                .contains(GatewayProblemHandler.Problem.SERVICE_UNAVAILABLE);
        assertThat(GatewayProblemHandler.classify(new UnknownHostException("search-service")))
                .contains(GatewayProblemHandler.Problem.SERVICE_UNAVAILABLE);
    }

    @Test
    void otherErrorsAreLeftToTheDefaultHandler() {
        assertThat(GatewayProblemHandler.classify(new IllegalStateException("boom")))
                .isEmpty();
        assertThat(GatewayProblemHandler.classify(new ResponseStatusException(HttpStatus.NOT_FOUND)))
                .isEmpty();
    }

    @Test
    void escapesTheRequestPathInTheBody() {
        String json = GatewayProblemHandler.Problem.UPSTREAM_TIMEOUT.toJson(
                "/api/v1/\"x\"\\", "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21");

        assertThat(json).contains("\"instance\":\"/api/v1/\\\"x\\\"\\\\\"");
    }
}
