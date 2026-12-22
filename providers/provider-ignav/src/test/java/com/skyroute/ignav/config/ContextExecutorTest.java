package com.skyroute.ignav.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.adapters.in.web.CorrelationIdFilter;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** NFR11.1: a log line of the thread of the call has the correlation ID of its request, and only of that one. */
class ContextExecutorTest {

    @AfterEach
    void forget() {
        MDC.remove(CorrelationIdFilter.LOG_KEY);
    }

    @Test
    void eachTaskSeesTheCorrelationIdOfTheThreadThatStartedIt() throws Exception {
        try (ExecutorService executor = ContextExecutor.create()) {
            MDC.put(CorrelationIdFilter.LOG_KEY, "first");
            String first = executor.submit(ContextExecutorTest::correlationId).get();
            MDC.remove(CorrelationIdFilter.LOG_KEY);
            String none = executor.submit(ContextExecutorTest::correlationId).get();

            assertThat(first).isEqualTo("first on a virtual thread");
            assertThat(none).isEqualTo("null on a virtual thread");
        }
    }

    private static String correlationId() {
        return MDC.get(CorrelationIdFilter.LOG_KEY)
                + (Thread.currentThread().isVirtual() ? " on a virtual thread" : "");
    }
}
