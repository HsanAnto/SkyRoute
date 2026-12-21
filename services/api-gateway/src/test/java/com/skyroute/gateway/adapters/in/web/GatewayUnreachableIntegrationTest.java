package com.skyroute.gateway.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.gateway.contract.OpenApiContract;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

/** With nothing listening for search-service the gateway answers 503 /problems/service-unavailable (C8). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GatewayUnreachableIntegrationTest {

    private static final String FRONTEND_ORIGIN = "http://localhost:4200";
    private static final String UUID_PATTERN = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    @LocalServerPort
    int port;

    WebTestClient client;

    @DynamicPropertySource
    static void stoppedSearchService(DynamicPropertyRegistry registry) throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        registry.add("skyroute.gateway.search-service-url", () -> "http://127.0.0.1:" + closedPort);
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Test
    void answers503ServiceUnavailableWithCorrelationAndCorsHeaders() {
        EntityExchangeResult<String> result = client.post()
                .uri("/api/v1/searches")
                .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isEqualTo(503)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader()
                .valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN)
                .expectBody(String.class)
                .returnResult();

        String correlationId = result.getResponseHeaders().getFirst("X-Correlation-Id");
        assertThat(correlationId).matches(UUID_PATTERN);
        assertThat(result.getResponseBody())
                .contains("\"type\":\"/problems/service-unavailable\"")
                .contains("\"status\":503")
                .contains("\"correlationId\":\"" + correlationId + "\"");
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", result.getResponseBody()))
                .isEmpty();
    }

    @Test
    void answersWithinTheConnectBudget() {
        long started = System.nanoTime();

        client.post()
                .uri("/api/v1/searches")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isEqualTo(503);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
    }
}
