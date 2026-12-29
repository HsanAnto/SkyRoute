package com.skyroute.search.config;

import com.skyroute.search.adapters.out.circuit.SiteCircuit;
import com.skyroute.search.adapters.out.http.ProviderClient;
import com.skyroute.search.adapters.out.redis.RedisAccess;
import com.skyroute.search.adapters.out.redis.RedisBookingLinksAdapter;
import com.skyroute.search.adapters.out.redis.RedisClientSettings;
import com.skyroute.search.adapters.out.redis.RedisQuotaAdapter;
import com.skyroute.search.adapters.out.redis.RedisStoredResultsAdapter;
import com.skyroute.search.adapters.out.reference.AirportSnapshot;
import com.skyroute.search.adapters.out.reference.ExchangeRatesFile;
import com.skyroute.search.adapters.out.telemetry.LinkTelemetry;
import com.skyroute.search.adapters.out.telemetry.QuotaGauges;
import com.skyroute.search.adapters.out.telemetry.SearchTelemetry;
import com.skyroute.search.application.AskSite;
import com.skyroute.search.application.GetOffer;
import com.skyroute.search.application.RequestBookingLink;
import com.skyroute.search.application.SearchFlights;
import com.skyroute.search.application.Site;
import com.skyroute.search.application.SuggestAirports;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchRequestValidator;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.web.client.RestClient;

/** Wires the use cases to their ports; the application layer itself has no Spring dependency. */
@Configuration(proxyBeanMethods = false)
public class SearchServiceConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SearchServiceConfiguration.class);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean(destroyMethod = "close")
    ExecutorService contextExecutor() {
        return ContextExecutor.create();
    }

    @Bean
    AirportSnapshot airportSnapshot() {
        return new AirportSnapshot(AirportSnapshot.FILE);
    }

    @Bean
    ExchangeRatesFile exchangeRatesFile(SearchProperties properties) {
        return new ExchangeRatesFile(properties.exchangeRatesFile());
    }

    @Bean
    LettuceClientOptionsBuilderCustomizer redisClientOptions() {
        return RedisClientSettings::applyTo;
    }

    @Bean
    ClientResourcesBuilderCustomizer redisClientResources() {
        return RedisClientSettings::applyTo;
    }

    @Bean
    LettuceClientConfigurationBuilderCustomizer redisCommandTimeout() {
        return client -> client.commandTimeout(RedisClientSettings.TIME_LIMIT);
    }

    @Bean
    RedisAccess redisAccess(
            RedisConnectionFactory connections,
            ExecutorService contextExecutor,
            MeterRegistry meters,
            Environment environment) {
        // Fails here, naming the variable, when no address is set. Spring Boot would take the unresolved text as a
        // host.
        environment.getRequiredProperty("spring.data.redis.host");
        return new RedisAccess(connections, contextExecutor, meters);
    }

    @Bean
    RedisStoredResultsAdapter redisStoredResultsAdapter(RedisAccess redis) {
        return new RedisStoredResultsAdapter(redis);
    }

    @Bean
    RedisQuotaAdapter redisQuotaAdapter(RedisAccess redis) {
        return new RedisQuotaAdapter(redis);
    }

    @Bean
    ActiveSites activeSites(RestClient.Builder builder, SearchProperties properties, ExecutorService contextExecutor) {
        List<Site> sites = new ArrayList<>();
        properties.providers().forEach((provider, settings) -> {
            if (settings.active()) {
                ProviderProfile profile = settings.toProfile(provider);
                warnWhenUsedUp(profile);
                ProviderClient.Limits limits = new ProviderClient.Limits(
                        settings.connectTimeout(),
                        longer(settings.searchTimeout(), properties.ignav().linkTimeout()));
                sites.add(new Site(
                        profile,
                        new ProviderClient(
                                provider, builder, URI.create(settings.baseUrl()), limits, contextExecutor)));
            }
        });
        return new ActiveSites(sites);
    }

    /** A search and a live check bring the limit of the site, a link the limit that all sites share. */
    private static Duration longer(Duration siteLimit, Duration linkLimit) {
        return siteLimit.compareTo(linkLimit) > 0 ? siteLimit : linkLimit;
    }

    /** Valid, but every search will skip the provider (BR6.2). */
    private static void warnWhenUsedUp(ProviderProfile profile) {
        if (profile.usedUpBeforeTheFirstCall()) {
            log.atWarn()
                    .addKeyValue("provider", profile.provider())
                    .addKeyValue("callsAlreadyUsed", profile.callsAlreadyUsed())
                    .addKeyValue("cutOff", profile.lifetimeCutOff().getAsLong())
                    .log("calls already used reach the cut-off");
        }
    }

    @Bean
    SearchTelemetry searchTelemetry(ObservationRegistry observations, MeterRegistry meters, ActiveSites active) {
        return new SearchTelemetry(observations, meters, active.profiles());
    }

    @Bean
    QuotaGauges quotaGauges(ActiveSites active, RedisQuotaAdapter quota, Clock clock, MeterRegistry meters) {
        return new QuotaGauges(
                active.profiles(), provider -> quota.used(provider, QuotaPeriods.at(clock.instant())), meters);
    }

    @Bean
    @SuppressWarnings("java:S107") // one parameter per port
    SearchFlights searchFlights(
            ActiveSites active,
            SearchProperties properties,
            AirportSnapshot airports,
            RedisStoredResultsAdapter results,
            RedisQuotaAdapter quota,
            ExchangeRatesFile rates,
            SearchTelemetry telemetry,
            ExecutorService contextExecutor,
            Clock clock) {
        List<AskSite> parts = active.sites().stream()
                .map(site -> new AskSite(
                        site.profile(),
                        properties.retry(),
                        site.port(),
                        circuit(site.profile().provider(), properties, telemetry),
                        results,
                        quota,
                        rates,
                        telemetry,
                        clock,
                        System::nanoTime,
                        Thread::sleep,
                        SearchServiceConfiguration::newId))
                .toList();
        return new SearchFlights(
                new SearchRequestValidator(airports.airports()::contains, clock),
                parts,
                rates,
                properties.bestWeights(),
                telemetry,
                contextExecutor,
                System::nanoTime,
                SearchServiceConfiguration::newId);
    }

    private static SiteCircuit circuit(Provider provider, SearchProperties properties, SearchTelemetry telemetry) {
        SiteCircuit circuit = new SiteCircuit(provider, properties.circuit(), System::nanoTime);
        telemetry.watchCircuit(provider, circuit::state);
        return circuit;
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }

    @Bean
    GetOffer getOffer(ActiveSites active, RedisStoredResultsAdapter results, ExchangeRatesFile rates) {
        return new GetOffer(active.sites(), results, rates);
    }

    @Bean
    RedisBookingLinksAdapter redisBookingLinksAdapter(RedisAccess redis) {
        return new RedisBookingLinksAdapter(redis);
    }

    @Bean
    LinkTelemetry linkTelemetry(ObservationRegistry observations, MeterRegistry meters) {
        return new LinkTelemetry(observations, meters);
    }

    @Bean
    @SuppressWarnings("java:S107") // one parameter per port
    RequestBookingLink requestBookingLink(
            ActiveSites active,
            SearchProperties properties,
            RedisBookingLinksAdapter links,
            RedisQuotaAdapter quota,
            LinkTelemetry telemetry,
            Clock clock) {
        return new RequestBookingLink(
                active.sites(),
                links,
                quota,
                telemetry,
                properties.ignav().linkTimeout(),
                clock,
                System::nanoTime,
                Thread::sleep,
                SearchServiceConfiguration::newId);
    }

    @Bean
    SuggestAirports suggestAirports(AirportSnapshot airports) {
        return new SuggestAirports(airports);
    }
}
