package com.skyroute.ignav.config;

import com.skyroute.ignav.adapters.in.web.CorrelationIdFilter;
import io.micrometer.context.ContextExecutorService;
import io.micrometer.context.ContextRegistry;
import io.micrometer.context.ContextSnapshotFactory;
import io.micrometer.context.ThreadLocalAccessor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.MDC;

/**
 * Runs each task on its own virtual thread and carries the correlation ID and the current span of the calling thread
 * to it (NFR11.1). A copy of the one in search-service, because services share no code.
 */
public final class ContextExecutor {

    static {
        ContextRegistry.getInstance().registerThreadLocalAccessor(new CorrelationIdAccessor());
    }

    private ContextExecutor() {}

    public static ExecutorService create() {
        ContextSnapshotFactory snapshots = ContextSnapshotFactory.builder().build();
        return ContextExecutorService.wrap(Executors.newVirtualThreadPerTaskExecutor(), snapshots::captureAll);
    }

    /** The entry {@code correlationId} of the logging context. */
    private static final class CorrelationIdAccessor implements ThreadLocalAccessor<String> {

        @Override
        public Object key() {
            return CorrelationIdFilter.LOG_KEY;
        }

        @Override
        public String getValue() {
            return MDC.get(CorrelationIdFilter.LOG_KEY);
        }

        @Override
        public void setValue(String value) {
            MDC.put(CorrelationIdFilter.LOG_KEY, value);
        }

        @Override
        public void setValue() {
            MDC.remove(CorrelationIdFilter.LOG_KEY);
        }
    }
}
