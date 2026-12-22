package com.skyroute.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.gateway.ApiGatewayApplication;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Prometheus reads the metrics of the gateway, and nothing pushes them: the Collector takes only traces. The gateway is
 * started as a process does it, because {@code @SpringBootTest} turns every metrics export off by itself.
 */
class MetricsExportTest {

    @Test
    void theMetricsAreReadByPrometheusAndNeverPushed() {
        try (ConfigurableApplicationContext gateway = SpringApplication.run(
                ApiGatewayApplication.class,
                "--spring.profiles.active=test",
                "--server.port=0",
                "--management.server.port=0")) {
            assertThat(gateway.getBeanProvider(OtlpMeterRegistry.class)).isEmpty();
            assertThat(gateway.getBeanProvider(PrometheusMeterRegistry.class)).hasSize(1);
        }
    }
}
