package com.skyroute.search.adapters.out.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.Authenticator;
import java.net.CookieManager;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RenewableHttpClientTest {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch slowAnswer = new CountDownLatch(1);
    private final CountDownLatch slowRequestArrived = new CountDownLatch(1);
    private final List<HttpClient> made = new ArrayList<>();
    private final RenewableHttpClient client = new RenewableHttpClient(() -> {
        HttpClient next = HttpClient.newHttpClient();
        made.add(next);
        return next;
    });
    private HttpServer server;

    @BeforeEach
    void startServer() throws Exception {
        // Room for every connection of a test at once: with the default of 50 the system refuses some of them.
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 1000);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            if (exchange.getRequestURI().getPath().equals("/slow")) {
                slowRequestArrived.countDown();
                await(slowAnswer);
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        slowAnswer.countDown();
        made.forEach(HttpClient::shutdownNow);
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void aRequestInProgressEndsWellWhenTheClientIsReplaced() throws Exception {
        CompletableFuture<HttpResponse<Void>> slow = client.sendAsync(request("/slow"), BodyHandlers.discarding());
        assertThat(slowRequestArrived.await(5, TimeUnit.SECONDS)).isTrue();

        client.closeUnfinished();
        assertThat(slow).isNotDone();
        slowAnswer.countDown();

        assertThat(slow.get(5, TimeUnit.SECONDS).statusCode()).isEqualTo(204);
    }

    @Test
    void theReplacedClientEndsAndTheNewOneTakesTheNextRequest() throws Exception {
        client.closeUnfinished();

        assertThat(made).hasSize(2);
        assertThat(made.getFirst().awaitTermination(Duration.ofSeconds(5))).isTrue();
        assertThat(client.sendAsync(request("/"), BodyHandlers.discarding(), null)
                        .get(5, TimeUnit.SECONDS)
                        .statusCode())
                .isEqualTo(204);
        assertThat(made.getLast().isTerminated()).isFalse();
    }

    @Test
    void noRequestIsRefusedWhileTheClientIsReplacedAgainAndAgain() throws Exception {
        List<CompletableFuture<HttpResponse<Void>>> answers = new ArrayList<>();
        CompletableFuture<Void> replacing = CompletableFuture.runAsync(
                () -> {
                    for (int i = 0; i < 50; i++) {
                        client.closeUnfinished();
                    }
                },
                executor);

        for (int i = 0; i < 200; i++) {
            answers.add(client.sendAsync(request("/"), BodyHandlers.discarding()));
        }

        replacing.get(10, TimeUnit.SECONDS);
        for (CompletableFuture<HttpResponse<Void>> answer : answers) {
            assertThat(answer.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(204);
        }
    }

    @Test
    void hasTheSettingsOfTheClientInUseAlsoAfterItWasReplaced() throws Exception {
        CookieManager cookies = new CookieManager();
        ProxySelector proxy = ProxySelector.of(new InetSocketAddress("proxy.invalid", 3128));
        Authenticator authenticator = new Authenticator() {};
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, null, null);
        SSLParameters parameters = new SSLParameters(null, new String[] {"TLSv1.3"});
        RenewableHttpClient configured = new RenewableHttpClient(() -> HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(7))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .cookieHandler(cookies)
                .proxy(proxy)
                .authenticator(authenticator)
                .executor(executor)
                .sslContext(context)
                .sslParameters(parameters)
                .build());

        configured.closeUnfinished();

        assertThat(configured.connectTimeout()).contains(Duration.ofSeconds(7));
        assertThat(configured.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(configured.version()).isEqualTo(HttpClient.Version.HTTP_1_1);
        assertThat(configured.cookieHandler()).containsSame(cookies);
        assertThat(configured.proxy()).containsSame(proxy);
        assertThat(configured.authenticator()).containsSame(authenticator);
        assertThat(configured.executor()).containsSame(executor);
        assertThat(configured.sslContext()).isSameAs(context);
        assertThat(configured.sslParameters().getProtocols()).containsExactly("TLSv1.3");
    }

    /** It would hold the lock for the whole call, so that no other call could start. */
    @Test
    void refusesACallThatWouldHoldTheLock() {
        HttpRequest request = request("/");

        assertThatThrownBy(() -> client.send(request, BodyHandlers.discarding()))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("use sendAsync");
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path))
                .timeout(Duration.ofSeconds(10))
                .build();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
