package com.skyroute.search.config;

import com.skyroute.search.adapters.out.http.IgnavProviderClient;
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
import com.skyroute.search.application.GetOffer;
import com.skyroute.search.application.RequestBookingLink;
import com.skyroute.search.application.SearchFlights;
import com.skyroute.search.application.SuggestAirports;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchRequestValidator;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.time.Clock;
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
    ProviderProfile ignavProfile(SearchProperties properties) {
        ProviderProfile profile = properties.ignav().toProfile(Provider.IGNAV);
        if (profile.usedUpBeforeTheFirstCall()) {
            // Valid, but every search will skip the provider (BR6.2).
            log.atWarn()
                    .addKeyValue("provider", profile.provider())
                    .addKeyValue("callsAlreadyUsed", profile.callsAlreadyUsed())
                    .addKeyValue("cutOff", profile.lifetimeCutOff().getAsLong())
                    .log("calls already used reach the cut-off");
        }
        return profile;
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
    IgnavProviderClient ignavProviderClient(
            RestClient.Builder builder, SearchProperties properties, ExecutorService contextExecutor) {
        ProviderSettings ignav = properties.ignav();
        return new IgnavProviderClient(
                builder,
                URI.create(ignav.baseUrl()),
                new IgnavProviderClient.Limits(ignav.searchTimeout(), ignav.linkTimeout(), ignav.connectTimeout()),
                contextExecutor);
    }

    @Bean
    SearchTelemetry searchTelemetry(ObservationRegistry observations, MeterRegistry meters) {
        return new SearchTelemetry(observations, meters);
    }

    @Bean
    QuotaGauges quotaGauges(ProviderProfile profile, RedisQuotaAdapter quota, Clock clock, MeterRegistry meters) {
        return new QuotaGauges(profile, () -> quota.used(profile.provider(), QuotaPeriods.at(clock.instant())), meters);
    }

    @Bean
    @SuppressWarnings("java:S107") // one parameter per port
    SearchFlights searchFlights(
            ProviderProfile profile,
            AirportSnapshot airports,
            IgnavProviderClient provider,
            RedisStoredResultsAdapter results,
            RedisQuotaAdapter quota,
            ExchangeRatesFile rates,
            SearchTelemetry telemetry,
            Clock clock) {
        SearchRequestValidator validator = new SearchRequestValidator(airports.airports()::contains, clock);
        return new SearchFlights(
                profile,
                validator,
                provider,
                results,
                quota,
                rates,
                telemetry,
                clock,
                System::nanoTime,
                () -> UUID.randomUUID().toString());
    }

    @Bean
    GetOffer getOffer(ProviderProfile profile, RedisStoredResultsAdapter results, ExchangeRatesFile rates) {
        return new GetOffer(profile, results, rates);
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
            ProviderProfile profile,
            SearchProperties properties,
            IgnavProviderClient provider,
            RedisBookingLinksAdapter links,
            RedisQuotaAdapter quota,
            LinkTelemetry telemetry,
            Clock clock) {
        return new RequestBookingLink(
                profile,
                provider,
                links,
                quota,
                telemetry,
                properties.ignav().linkTimeout(),
                clock,
                System::nanoTime,
                Thread::sleep,
                () -> UUID.randomUUID().toString());
    }

    @Bean
    SuggestAirports suggestAirports(AirportSnapshot airports) {
        return new SuggestAirports(airports);
    }
}
