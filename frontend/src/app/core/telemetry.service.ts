import { Injectable } from '@angular/core';
import { Span, context, propagation, trace } from '@opentelemetry/api';
import { ExportResult, ExportResultCode, W3CTraceContextPropagator } from '@opentelemetry/core';
import { OTLPTraceExporter } from '@opentelemetry/exporter-trace-otlp-http';
import { registerInstrumentations } from '@opentelemetry/instrumentation';
import { FetchInstrumentation } from '@opentelemetry/instrumentation-fetch';
import { resourceFromAttributes } from '@opentelemetry/resources';
import {
  AlwaysOnSampler,
  BatchSpanProcessor,
  ReadableSpan,
  SpanExporter,
  SpanProcessor,
  StackContextManager,
  TracerProvider,
} from '@opentelemetry/sdk-trace';
import { CORRELATION_HEADER } from './api-client';
import { RuntimeConfig } from './runtime-config';

/** Bounded span queue: at most 512 spans wait for export; older ones are dropped, never the page. */
export const MAX_QUEUED_SPANS = 512;

/**
 * Browser tracing (BR2.6, NFR16.2): one span per API call through the fetch instrumentation, W3C trace context sent
 * only to the gateway origin, batched OTLP HTTP export to the Collector. Telemetry never breaks the page: export
 * errors are swallowed and logged at debug level only, and URL queries and bodies are never recorded.
 */
@Injectable({ providedIn: 'root' })
export class TelemetryService {
  private provider: TracerProvider | null = null;
  private disableInstrumentations: (() => void) | null = null;

  /**
   * @param exporter replaces the OTLP exporter in tests
   * @param processor replaces the batch processor in tests
   */
  start(config: RuntimeConfig, exporter?: SpanExporter, processor?: SpanProcessor): void {
    if (this.provider) {
      return;
    }
    try {
      const safeExporter = new SafeExporter(
        exporter ?? new OTLPTraceExporter({ url: config.otlpTracesUrl }),
      );
      this.provider = new TracerProvider({
        resource: resourceFromAttributes({ 'service.name': 'frontend' }),
        sampler: new AlwaysOnSampler(),
        spanProcessors: [
          processor ??
            new BatchSpanProcessor({
              exporter: safeExporter,
              maxQueueSize: MAX_QUEUED_SPANS,
              maxExportBatchSize: MAX_QUEUED_SPANS,
              scheduledDelayMillis: 1_000,
              exportTimeoutMillis: 5_000,
            }),
        ],
      });
      trace.setGlobalTracerProvider(this.provider);
      context.setGlobalContextManager(new StackContextManager().enable());
      propagation.setGlobalPropagator(new W3CTraceContextPropagator());

      const gatewayOrigin = new URL(config.apiBaseUrl).origin;
      this.disableInstrumentations = registerInstrumentations({
        tracerProvider: this.provider,
        instrumentations: [
          new FetchInstrumentation({
            propagateTraceHeaderCorsUrls: [new RegExp(`^${escapeRegExp(gatewayOrigin)}(/|$)`)],
            ignoreUrls: [new RegExp(`^${escapeRegExp(config.otlpTracesUrl)}`)],
            ignoreNetworkEvents: true,
            applyCustomAttributesOnSpan: (span, request) => describeCall(span, request),
          }),
        ],
      });
    } catch (error) {
      console.debug('Telemetry could not start', error);
      this.provider = null;
    }
  }

  /** Stops tracing and clears the global registrations (used by tests and on shutdown). */
  async stop(): Promise<void> {
    this.disableInstrumentations?.();
    this.disableInstrumentations = null;
    const provider = this.provider;
    this.provider = null;
    trace.disable();
    context.disable();
    propagation.disable();
    try {
      await provider?.shutdown();
    } catch (error) {
      console.debug('Telemetry shutdown failed', error);
    }
  }
}

/** Names the span after the route, adds `correlation.id`, and keeps only the URL without its query. */
function describeCall(span: Span, request: Request | RequestInit): void {
  const attributes = (span as unknown as { attributes?: Record<string, unknown> }).attributes ?? {};
  const fullUrl = typeof attributes['url.full'] === 'string' ? attributes['url.full'] : null;
  const method =
    typeof attributes['http.request.method'] === 'string'
      ? attributes['http.request.method']
      : 'HTTP';
  if (fullUrl) {
    try {
      const url = new URL(fullUrl);
      span.setAttribute('url.full', `${url.origin}${url.pathname}`);
      span.updateName(`${method} ${url.pathname}`);
    } catch {
      span.setAttribute('url.full', '');
    }
  }
  const correlationId = new Headers(request.headers).get(CORRELATION_HEADER);
  if (correlationId) {
    span.setAttribute('correlation.id', correlationId);
  }
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** Never lets an export failure escape: the result is reported as failed and logged at debug level. */
export class SafeExporter implements SpanExporter {
  constructor(private readonly inner: SpanExporter) {}

  export(spans: ReadableSpan[], resultCallback: (result: ExportResult) => void): void {
    try {
      this.inner.export(spans, (result) => {
        if (result.code !== ExportResultCode.SUCCESS) {
          console.debug('Span export failed', result.error);
        }
        resultCallback(result);
      });
    } catch (error) {
      console.debug('Span export failed', error);
      resultCallback({ code: ExportResultCode.FAILED, error: error as Error });
    }
  }

  async shutdown(): Promise<void> {
    try {
      await this.inner.shutdown();
    } catch (error) {
      console.debug('Span exporter shutdown failed', error);
    }
  }

  async forceFlush(): Promise<void> {
    try {
      await this.inner.forceFlush?.();
    } catch (error) {
      console.debug('Span export flush failed', error);
    }
  }
}
