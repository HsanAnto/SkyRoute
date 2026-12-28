package com.skyroute.search;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.skyroute.search.support.SiteAnswers.airOffers;
import static com.skyroute.search.support.SiteAnswers.serpApiOffers;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import com.skyroute.search.support.TcpProxy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * The service as a process: started and stopped by each test, with Redis behind a proxy that can delay it or take it
 * away (NFR1.1, NFR4.2 to NFR4.4, NFR13.3, NFR13.4, NFR17.1).
 */
class WholeServiceTest {

    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String ADAPTER_PATH = "/internal/v1/offers/search";
    private static final String ADAPTER_LINK_PATH = "/internal/v1/offers/booking-link";
    private static final Pattern OFFER_ID = Pattern.compile("\"offerId\":\"([^\"]+)\"");

    private static final String[] SHORTER_LIMITS = {
        "--skyroute.search.ignav.search-timeout=4000ms", "--skyroute.search.ignav.link-timeout=3500ms"
    };

    private static RedisTestClient redis;

    private final WireMockServer adapter =
            new WireMockServer(options().dynamicPort().containerThreads(80));
    private final WireMockServer serpApi =
            new WireMockServer(options().dynamicPort().containerThreads(80));
    private final WireMockServer air =
            new WireMockServer(options().dynamicPort().containerThreads(80));
    private final TcpProxy proxy = new TcpProxy(
            RedisContainers.shared().getHost(), RedisContainers.shared().getMappedPort(RedisContainers.PORT));
    private ConfigurableApplicationContext service;

    @BeforeAll
    static void connect() {
        redis = new RedisTestClient(RedisContainers.shared()).connected();
    }

    @AfterAll
    static void disconnect() {
        redis.close();
    }

    @BeforeEach
    void prepare() {
        redis.redis.delete(redis.redis.keys("search:*"));
        redis.redis.delete("quota:IGNAV");
        redis.redis.delete("quota:SERPAPI");
        adapter.start();
        adapterAnswers(okAnswer());
    }

    @AfterEach
    void stop() {
        if (service != null) {
            service.close();
        }
        proxy.close();
        adapter.stop();
        serpApi.stop();
        air.stop();
    }

    @Test
    void anEqualSearchAndTheOfferDetailsNeedNoAdapter() {
        start();
        HttpResponse<String> first = search(30);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("\"fromCache\":false");
        adapter.stop();

        HttpResponse<String> second = search(30);

        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(second.body()).contains("\"fromCache\":true", "\"status\":\"COMPLETE\"");
        assertThat(get(offerPath(second)).statusCode()).isEqualTo(200);
        assertThat(search(31).statusCode()).isEqualTo(503);
    }

    @Test
    void aSearchThatNeverReachedTheAdapterIsGivenBack() {
        start();
        adapter.stop();

        assertThat(search(30).statusCode()).isEqualTo(503);

        assertThat(redis.hash("quota:IGNAV")).as("given back").containsEntry("lifetime", "0");
    }

    @Test
    void aSearchThatWasSentStaysCountedWhenItTimesOut() {
        start(SHORTER_LIMITS);
        adapterAnswers(okAnswer().withFixedDelay(10_000));

        assertThat(search(30).statusCode()).isEqualTo(503);

        assertThat(redis.hash("quota:IGNAV")).containsEntry("lifetime", "1");
    }

    /** A search takes at most 0.8 s more than the limit of its call. The shorter limit only makes the test shorter. */
    @Test
    void theLongestPathEndsBeforeTheGatewayGivesUp() {
        start(SHORTER_LIMITS);
        proxy.delay(Duration.ofMillis(150));
        adapterAnswers(okAnswer().withFixedDelay(3_900));

        long started = System.nanoTime();
        assertThat(search(30).statusCode()).isEqualTo(200);
        assertThat(since(started)).isBetween(Duration.ofMillis(4_200), Duration.ofMillis(4_800));

        adapterAnswers(okAnswer().withFixedDelay(10_000));
        started = System.nanoTime();
        assertThat(search(31).statusCode()).isEqualTo(503);
        assertThat(since(started)).isBetween(Duration.ofMillis(4_300), Duration.ofMillis(4_800));
    }

    /** A press takes at most 1 s more than the limit of its call. */
    @Test
    void theLongestPressEndsBeforeTheGatewayGivesUp() {
        start(SHORTER_LIMITS);
        String offer = pressPath(search(30));
        proxy.delay(Duration.ofMillis(100));
        adapterAnswersLinks(linkFound().withFixedDelay(10_000));

        long started = System.nanoTime();
        CompletableFuture<HttpResponse<String>> waiting = CompletableFuture.supplyAsync(() -> {
            awaitClaim();
            return post(offer);
        });
        assertThat(post(offer).statusCode()).isEqualTo(503);
        assertThat(since(started)).isBetween(Duration.ofMillis(3_500), Duration.ofMillis(4_500));
        assertThat(waiting.join().statusCode()).isEqualTo(503);
        assertThat(since(started)).as("the press that waited").isLessThan(Duration.ofMillis(4_500));

        assertThat(linkCalls()).as("one call for both").isEqualTo(1);
        assertThat(redis.hash("quota:IGNAV")).as("it was sent").containsEntry("lifetime", "1");
    }

    @Test
    void aLinkThatIsKnownNeedsNoAdapterAndSurvivesRedisGoingAway() throws InterruptedException {
        start();
        adapterAnswersLinks(linkFound());
        String offer = pressPath(search(30));
        HttpResponse<String> first = post(offer);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("https://www.example.com/book");
        adapter.stop();
        assertThat(post(offer).body()).isEqualTo(first.body());

        proxy.down();
        long started = System.nanoTime();
        HttpResponse<String> withoutRedis = post(offer);
        assertThat(withoutRedis.statusCode()).isEqualTo(503);
        assertThat(withoutRedis.body()).contains("/problems/service-unavailable");
        assertThat(since(started)).as("nobody waits for Redis").isLessThan(Duration.ofMillis(500));

        proxy.up();
        started = System.nanoTime();
        while (post(offer).statusCode() != 200) {
            assertThat(since(started)).as("Redis did not come back").isLessThan(Duration.ofSeconds(10));
            Thread.sleep(50);
        }
        assertThat(post(offer).body()).isEqualTo(first.body());
    }

    @Test
    void aStopDuringAPressAnswersItAndSettlesItsReservation() {
        start();
        adapterAnswersLinks(linkFound().withFixedDelay(2_000));
        String offer = pressPath(search(30));
        CompletableFuture<HttpResponse<String>> running = CompletableFuture.supplyAsync(() -> post(offer));
        awaitClaim();
        while (linkCalls() == 0) {
            pause();
        }

        service.close();

        assertThat(running.join().statusCode()).isEqualTo(200);
        assertThat(redis.hash("quota:IGNAV"))
                .as("the simulated call was given back")
                .containsEntry("lifetime", "0");
        assertThat(redis.redis.keys("search:link:*")).hasSize(1);
        assertThat(redis.redis.keys("search:claim:*")).isEmpty();
    }

    @Test
    void startsWithoutRedisAndRecoversWithinTenSeconds() {
        proxy.down();
        start();

        assertThat(get("/api/v1/airports?query=bog").statusCode()).isEqualTo(200);
        assertThat(health()).contains("\"status\":\"UP\"");
        HttpResponse<String> search = search(30);
        assertThat(search.statusCode()).isEqualTo(503);
        assertThat(search.body()).contains("/problems/no-provider-available");
        assertThat(adapter.getAllServeEvents()).as("no call without a counter").isEmpty();

        proxy.up();
        assertThat(recovery()).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void comesBackAfterRedisWasGoneForAMinute() throws InterruptedException {
        start();
        HttpResponse<String> before = search(30);
        assertThat(before.statusCode()).isEqualTo(200);

        proxy.down();
        long down = System.nanoTime();
        while (since(down).compareTo(Duration.ofSeconds(60)) < 0) {
            long started = System.nanoTime();
            assertThat(search(30).statusCode()).isEqualTo(503);
            HttpResponse<String> offer = get(offerPath(before));
            assertThat(offer.statusCode()).isEqualTo(503);
            assertThat(offer.body()).contains("/problems/service-unavailable");
            assertThat(since(started)).as("nobody waits for Redis").isLessThan(Duration.ofMillis(500));
            assertThat(health()).contains("\"status\":\"UP\"");
            Thread.sleep(2_000);
        }
        assertThat(adapter.getAllServeEvents()).hasSize(1);

        proxy.up();
        assertThat(recovery()).isLessThan(Duration.ofSeconds(10));
        assertThat(search(30).body()).as("the stored result survived").contains("\"fromCache\":true");
    }

    @Test
    void aStopDuringASearchAnswersItAndSettlesItsReservation() throws InterruptedException {
        start();
        adapterAnswers(okAnswer().withFixedDelay(2_000));
        CompletableFuture<HttpResponse<String>> running = CompletableFuture.supplyAsync(() -> search(30));
        while (!"1".equals(redis.hash("quota:IGNAV").get("lifetime"))) {
            Thread.sleep(20);
        }

        service.close();

        assertThat(running.join().statusCode()).isEqualTo(200);
        assertThat(redis.hash("quota:IGNAV"))
                .as("the simulated call was given back")
                .containsEntry("lifetime", "0");
        assertThat(redis.redis.keys("search:*")).hasSize(1);
    }

    @Test
    void manySearchesAtOnceNeverPassTheDailyCap() {
        start();
        adapterAnswers(okAnswer()
                .withBody(fixture().replace("\"realCall\": false", "\"realCall\": true"))
                .withFixedDelay(300));

        List<CompletableFuture<HttpResponse<String>>> searches = new ArrayList<>();
        for (int day = 0; day < 40; day++) {
            int ahead = 30 + day;
            searches.add(CompletableFuture.supplyAsync(() -> search(ahead), Thread::startVirtualThread));
        }
        List<String> answers = searches.stream()
                .map(CompletableFuture::join)
                .map(HttpResponse::body)
                .toList();

        assertThat(adapter.getAllServeEvents()).hasSize(30);
        assertThat(answers).filteredOn(answer -> answer.contains("COMPLETE")).hasSize(30);
        assertThat(answers)
                .filteredOn(answer -> answer.contains("SKIPPED_QUOTA"))
                .hasSize(10);
        assertThat(redis.hash("quota:IGNAV")).containsEntry("lifetime", "30");
    }

    // ---- three sites

    @Test
    void threeSitesOfOneSecondTakeLittleMoreThanOne() {
        startThreeSites();
        adapterAnswers(okAnswer().withFixedDelay(1_000));
        answers(serpApi, serpApiOffers().withFixedDelay(1_000));
        answers(air, airOffers().withFixedDelay(1_000));

        long started = System.nanoTime();
        HttpResponse<String> answer = search(30);

        assertThat(since(started)).isBetween(Duration.ofMillis(1_000), Duration.ofMillis(2_000));
        assertThat(answer.body()).contains("\"status\":\"COMPLETE\"");
    }

    /** 12.3 s for Ignav, its retry included, and 0.8 s for the rest: the table "Longest path" of the design. */
    @Test
    void theLongestPathWithARetryEndsBeforeTheGatewayGivesUp() {
        startThreeSites();
        proxy.delay(Duration.ofMillis(150));
        adapter.stubFor(WireMock.post(urlEqualTo(ADAPTER_PATH))
                .inScenario("retry")
                .whenScenarioStateIs(Scenario.STARTED)
                .willSetStateTo("silent")
                .willReturn(aResponse().withStatus(500).withFixedDelay(1_900)));
        adapter.stubFor(WireMock.post(urlEqualTo(ADAPTER_PATH))
                .inScenario("retry")
                .whenScenarioStateIs("silent")
                .willReturn(okAnswer().withFixedDelay(14_000)));

        long started = System.nanoTime();
        HttpResponse<String> answer = search(30);

        assertThat(since(started)).isBetween(Duration.ofMillis(12_300), Duration.ofMillis(13_100));
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).contains("\"status\":\"PARTIAL\"", "\"provider\":\"IGNAV\",\"status\":\"TIMEOUT\"");
        assertThat(adapter.getAllServeEvents()).as("the call and its retry").hasSize(2);
        assertThat(redis.hash("quota:IGNAV")).as("both were sent").containsEntry("lifetime", "2");
    }

    @Test
    void aSilentSiteCostsItsOwnTimeAndNotTheOffersOfTheOthers() {
        startThreeSites();
        answers(serpApi, serpApiOffers().withFixedDelay(10_000));

        long started = System.nanoTime();
        HttpResponse<String> answer = search(30);

        assertThat(since(started)).isBetween(Duration.ofMillis(3_900), Duration.ofMillis(4_800));
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body())
                .contains(
                        "\"status\":\"PARTIAL\"",
                        "\"provider\":\"SERPAPI\",\"status\":\"TIMEOUT\"",
                        "\"provider\":\"IGNAV\",\"status\":\"OK\"",
                        "\"provider\":\"SKYROUTE_AIR\",\"status\":\"OK\"");
        assertThat(OFFER_ID.matcher(answer.body()).results()).hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    void withoutRedisOnlySkyRouteAirAnswersAndAllDoWhenItIsBack() {
        startThreeSites();

        proxy.down();
        long started = System.nanoTime();
        HttpResponse<String> without = search(30);
        assertThat(since(started)).isLessThan(Duration.ofMillis(1_000));
        assertThat(without.statusCode()).isEqualTo(200);
        assertThat(without.body())
                .contains(
                        "\"status\":\"PARTIAL\"",
                        "\"provider\":\"IGNAV\",\"status\":\"ERROR\"",
                        "\"provider\":\"SERPAPI\",\"status\":\"ERROR\"",
                        "\"provider\":\"SKYROUTE_AIR\",\"status\":\"OK\"");
        assertThat(adapter.getAllServeEvents()).as("no call without a counter").isEmpty();
        assertThat(serpApi.getAllServeEvents()).isEmpty();

        proxy.up();
        assertThat(recovery()).as("the circuits did not open").isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void aStopDuringASearchSettlesTheReservationOfEverySite() {
        startThreeSites();
        adapterAnswers(okAnswer().withFixedDelay(2_000));
        answers(serpApi, serpApiOffers().withFixedDelay(1_500));
        answers(air, airOffers().withFixedDelay(1_000));
        CompletableFuture<HttpResponse<String>> running = CompletableFuture.supplyAsync(() -> search(30));
        while (Stream.of(adapter, serpApi, air).anyMatch(site -> requests(site) == 0)) {
            pause();
        }
        assertThat(redis.hash("quota:IGNAV")).containsEntry("lifetime", "1");
        assertThat(redis.hash("quota:SERPAPI")).containsEntry("lifetime", "1");

        service.close();

        assertThat(running.join().body()).contains("\"status\":\"COMPLETE\"");
        assertThat(redis.hash("quota:IGNAV")).containsEntry("lifetime", "0");
        assertThat(redis.hash("quota:SERPAPI")).containsEntry("lifetime", "0");
        assertThat(redis.redis.keys("search:v2:*")).hasSize(2);
    }

    @Test
    void twentySearchesAtOnceAreAnsweredByEverySiteAndNothingIsLeftBehind() {
        startThreeSites();
        adapterAnswers(okAnswer().withFixedDelay(500));
        answers(serpApi, serpApiOffers().withFixedDelay(500));
        answers(air, airOffers().withFixedDelay(100));

        for (int round = 0; round < 3; round++) {
            int first = 30 + 20 * round;
            long started = System.nanoTime();
            List<CompletableFuture<HttpResponse<String>>> searches = IntStream.range(first, first + 20)
                    .mapToObj(day -> CompletableFuture.supplyAsync(() -> search(day), Thread::startVirtualThread))
                    .toList();
            assertThat(searches)
                    .extracting(CompletableFuture::join)
                    .allSatisfy(answer -> assertThat(answer.body()).contains("\"status\":\"COMPLETE\""));
            assertThat(since(started)).isLessThan(Duration.ofSeconds(5));
        }

        assertThat(List.of(adapter, serpApi, air))
                .extracting(site -> site.getAllServeEvents().size())
                .containsExactly(60, 60, 60);
        assertThat(redis.hash("quota:IGNAV")).as("all given back").containsEntry("lifetime", "0");
        assertThat(redis.hash("quota:SERPAPI")).containsEntry("lifetime", "0");
    }

    /** Every call is sent, fails fast and is tried again, and each of them counts. */
    @Test
    void retriesNeverPassTheDailyCap() {
        startThreeSites("--skyroute.search.circuit.calls-observed=1000");
        adapterAnswers(aResponse().withStatus(500).withFixedDelay(50));

        List<String> answers = IntStream.range(30, 70)
                .mapToObj(day -> CompletableFuture.supplyAsync(() -> search(day), Thread::startVirtualThread))
                .toList()
                .stream()
                .map(CompletableFuture::join)
                .map(HttpResponse::body)
                .toList();

        assertThat(adapter.getAllServeEvents()).hasSize(30);
        assertThat(redis.hash("quota:IGNAV")).containsEntry("lifetime", "30");
        assertThat(answers)
                .allSatisfy(answer -> assertThat(answer)
                        .contains("\"status\":\"PARTIAL\"", "\"provider\":\"SKYROUTE_AIR\",\"status\":\"OK\""));
        assertThat(answers)
                .filteredOn(answer -> answer.contains("SKIPPED_QUOTA"))
                .isNotEmpty();
    }

    /** NFR4.3: after 5 failures of the last 10 calls the site is left alone, and the others still answer. */
    @Test
    void aSiteThatKeepsFailingIsLeftAlone() {
        startThreeSites();
        answers(air, aResponse().withStatus(500));

        // The start has made one call or more that ended well; each search now adds two that failed.
        int day = 30;
        while (!search(day).body().contains("\"provider\":\"SKYROUTE_AIR\",\"status\":\"CIRCUIT_OPEN\"")) {
            assertThat(++day).as("the circuit did not open").isLessThan(36);
        }
        int calls = requests(air);
        assertThat(calls).isGreaterThanOrEqualTo(5);

        assertThat(search(40).body())
                .contains("\"status\":\"PARTIAL\"", "\"provider\":\"SKYROUTE_AIR\",\"status\":\"CIRCUIT_OPEN\"");
        assertThat(requests(air)).isEqualTo(calls);
    }

    private void startThreeSites(String... settings) {
        serpApi.start();
        air.start();
        answers(serpApi, serpApiOffers());
        answers(air, airOffers());
        List<String> all = new ArrayList<>(List.of(
                "--PROVIDER_SERPAPI_ACTIVE=true",
                "--PROVIDER_SERPAPI_URL=" + serpApi.baseUrl(),
                "--PROVIDER_SKYROUTE_AIR_ACTIVE=true",
                "--PROVIDER_SKYROUTE_AIR_URL=" + air.baseUrl()));
        all.addAll(List.of(settings));
        start(all.toArray(String[]::new));
    }

    private static void answers(WireMockServer site, ResponseDefinitionBuilder answer) {
        site.stubFor(WireMock.post(urlEqualTo(ADAPTER_PATH)).willReturn(answer));
    }

    /** Received, also when they are not answered yet. */
    private static int requests(WireMockServer site) {
        return site.findAll(postRequestedFor(urlEqualTo(ADAPTER_PATH))).size();
    }

    private void start(String... settings) {
        List<String> arguments = new ArrayList<>(List.of(
                "--spring.profiles.active=test",
                "--server.port=0",
                "--management.server.port=0",
                "--spring.data.redis.host=127.0.0.1",
                "--spring.data.redis.port=" + proxy.port(),
                "--skyroute.search.ignav.base-url=" + adapter.baseUrl()));
        arguments.addAll(List.of(settings));
        service = SpringApplication.run(SearchServiceApplication.class, arguments.toArray(String[]::new));
        if (proxy.isUp()) {
            recovery();
        }
    }

    /** Time until every site answers a search again; each try is another search, so none comes from the store. */
    private Duration recovery() {
        Set<String> stored = redis.redis.keys("search:*");
        long started = System.nanoTime();
        for (int day = 200; !search(day).body().contains("\"status\":\"COMPLETE\""); day++) {
            assertThat(since(started)).as("Redis did not come back").isLessThan(Duration.ofSeconds(15));
            pause();
        }
        Duration recovery = since(started);
        redis.redis.delete("quota:IGNAV");
        redis.redis.delete("quota:SERPAPI");
        Stream.of(adapter, serpApi, air).filter(WireMockServer::isRunning).forEach(WireMockServer::resetRequests);
        redis.redis.delete(redis.redis.keys("search:*").stream()
                .filter(key -> !stored.contains(key))
                .toList());
        return recovery;
    }

    private static void pause() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Duration since(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }

    private HttpResponse<String> search(int daysAhead) {
        String body = """
                {"origin":"BOG","destination":"MAD","departureDate":"%s",\
                "passengers":{"adults":1},"cabin":"ECONOMY","currency":"USD"}""".formatted(LocalDate.now(ZoneOffset.UTC).plusDays(daysAhead));
        return send(HttpRequest.newBuilder(URI.create(address("local.server.port") + "/api/v1/searches"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> get(String path) {
        return send(HttpRequest.newBuilder(URI.create(address("local.server.port") + path)));
    }

    private HttpResponse<String> post(String path) {
        return send(HttpRequest.newBuilder(URI.create(address("local.server.port") + path))
                .POST(HttpRequest.BodyPublishers.noBody()));
    }

    /** Waits until a press holds the claim of an offer. */
    private static void awaitClaim() {
        long started = System.nanoTime();
        while (redis.redis.keys("search:claim:*").isEmpty()) {
            assertThat(since(started)).as("no press took the claim").isLessThan(Duration.ofSeconds(5));
            pause();
        }
    }

    private int linkCalls() {
        return adapter.findAll(postRequestedFor(urlEqualTo(ADAPTER_LINK_PATH))).size();
    }

    private String health() {
        return send(HttpRequest.newBuilder(URI.create(address("local.management.port") + "/actuator/health")))
                .body();
    }

    private String address(String port) {
        return "http://localhost:" + service.getEnvironment().getRequiredProperty(port);
    }

    private static String offerPath(HttpResponse<String> search) {
        return "/api/v1/offers/" + firstOfferId(search) + "?currency=EUR&adults=1";
    }

    private static String pressPath(HttpResponse<String> search) {
        return "/api/v1/offers/" + firstOfferId(search) + "/booking-link";
    }

    private static String firstOfferId(HttpResponse<String> search) {
        var id = OFFER_ID.matcher(search.body());
        assertThat(id.find()).isTrue();
        return id.group(1);
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return HTTP.send(request.timeout(Duration.ofSeconds(15)).build(), BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void adapterAnswers(ResponseDefinitionBuilder answer) {
        adapter.stubFor(WireMock.post(urlEqualTo(ADAPTER_PATH)).willReturn(answer));
    }

    private void adapterAnswersLinks(ResponseDefinitionBuilder answer) {
        adapter.stubFor(WireMock.post(urlEqualTo(ADAPTER_LINK_PATH)).willReturn(answer));
    }

    private static ResponseDefinitionBuilder linkFound() {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"provider":"IGNAV","available":true,"bookingLink":"https://www.example.com/book",\
                        "latencyMs":5,"realCall":false}""");
    }

    private static ResponseDefinitionBuilder okAnswer() {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(fixture());
    }

    private static String fixture() {
        try (InputStream in = WholeServiceTest.class.getResourceAsStream("/adapter/ignav-two-offers.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
