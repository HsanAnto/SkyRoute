package com.skyroute.ignav.config;

import com.skyroute.ignav.adapters.out.http.IgnavClient;
import com.skyroute.ignav.adapters.out.telemetry.IgnavTelemetry;
import com.skyroute.ignav.application.FindBookingLink;
import com.skyroute.ignav.application.SearchFares;
import com.skyroute.ignav.domain.CallMode;
import com.skyroute.ignav.domain.InvalidSettingException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Wires the use cases to their ports; the application and domain layers have no Spring dependency. */
@Configuration(proxyBeanMethods = false)
public class IgnavConfiguration {

    private static final Logger log = LoggerFactory.getLogger(IgnavConfiguration.class);

    /** Decided before any client exists, and written to the log once (NFR11.5). */
    @Bean
    CallMode callMode(IgnavProperties properties, Environment environment) {
        CallMode mode = CallMode.resolve(
                properties.realApi(),
                properties.baseUrl(),
                properties.apiKey(),
                environment.acceptsProfiles(Profiles.of("test")));
        switch (mode) {
            case CallMode.StandIn standIn -> log.info("Ignav calls go to the stand-in");
            case CallMode.Real real -> log.warn("Real Ignav calls are ON and use the allowance");
        }
        return mode;
    }

    @Bean(destroyMethod = "close")
    ExecutorService contextExecutor() {
        return ContextExecutor.create();
    }

    @Bean
    IgnavClient ignavClient(CallMode mode, IgnavProperties properties, ExecutorService contextExecutor) {
        requireLongerThanConnecting("IGNAV_SEARCH_TIMEOUT_MS", properties.searchTimeout(), properties);
        requireLongerThanConnecting("IGNAV_LINK_TIMEOUT_MS", properties.linkTimeout(), properties);
        return new IgnavClient(
                mode.target(),
                properties.includeAgencies(),
                properties.searchTimeout(),
                properties.linkTimeout(),
                properties.connectTimeout(),
                contextExecutor);
    }

    private static void requireLongerThanConnecting(String variable, Duration timeout, IgnavProperties properties) {
        if (timeout.compareTo(properties.connectTimeout()) <= 0) {
            throw new InvalidSettingException(
                    variable,
                    "is not longer than the time to connect",
                    "Set it to more than " + properties.connectTimeout().toMillis() + ".");
        }
    }

    @Bean
    IgnavTelemetry ignavTelemetry(CallMode mode, ObservationRegistry observations, MeterRegistry meters) {
        return new IgnavTelemetry(observations, meters, mode.target().realCall());
    }

    @Bean
    SearchFares searchFares(IgnavClient ignav, IgnavTelemetry telemetry) {
        return new SearchFares(ignav, telemetry);
    }

    @Bean
    FindBookingLink findBookingLink(IgnavClient ignav, IgnavTelemetry telemetry, IgnavProperties properties) {
        return new FindBookingLink(ignav, telemetry, properties.includeAgencies());
    }
}
