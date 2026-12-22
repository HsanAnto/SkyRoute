import { ExportResultCode } from '@opentelemetry/core';
import {
  InMemorySpanExporter,
  ReadableSpan,
  SimpleSpanProcessor,
  SpanExporter,
} from '@opentelemetry/sdk-trace';
import { SafeExporter, TelemetryService } from './telemetry.service';

const CONFIG = {
  apiBaseUrl: 'http://localhost:8080',
  otlpTracesUrl: 'http://localhost:4318/v1/traces',
};
const CORRELATION_ID = '7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21';

describe('TelemetryService', () => {
  let service: TelemetryService;
  let sentHeaders: Map<string, Headers>;
  let spans: InMemorySpanExporter;

  beforeEach(() => {
    sentHeaders = new Map();
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = input instanceof Request ? input.url : String(input);
        sentHeaders.set(
          url,
          new Headers(init?.headers ?? (input instanceof Request ? input.headers : undefined)),
        );
        return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
      }),
    );
    spans = new InMemorySpanExporter();
    service = new TelemetryService();
    service.start(CONFIG, spans, new SimpleSpanProcessor({ exporter: spans }));
  });

  afterEach(async () => {
    await service.stop();
    vi.unstubAllGlobals();
  });

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, 600));
  }

  it('sends traceparent to the gateway origin only', async () => {
    await globalThis.fetch('http://localhost:8080/api/v1/searches', {
      method: 'POST',
      headers: {},
    });
    await globalThis.fetch('https://www.example.com/other', { method: 'GET', headers: {} });

    expect(sentHeaders.get('http://localhost:8080/api/v1/searches')?.get('traceparent')).toMatch(
      /^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/,
    );
    expect(sentHeaders.get('https://www.example.com/other')?.get('traceparent')).toBeNull();
  });

  it('records one span per call named after the route, with the correlation ID and no query', async () => {
    await globalThis.fetch('http://localhost:8080/api/v1/searches?secret=1', {
      method: 'POST',
      headers: { 'X-Correlation-Id': CORRELATION_ID },
      body: '{"origin":"BOG"}',
    });
    await settle();

    const finished: ReadableSpan[] = spans.getFinishedSpans();
    expect(finished).toHaveLength(1);
    expect(finished[0].name).toBe('POST /api/v1/searches');
    expect(finished[0].attributes['correlation.id']).toBe(CORRELATION_ID);
    expect(finished[0].attributes['url.full']).toBe('http://localhost:8080/api/v1/searches');
    expect(JSON.stringify(finished[0].attributes)).not.toContain('BOG');
  });

  function everyText(span: ReadableSpan): string {
    return JSON.stringify([span.name, span.attributes, span.events, span.status]);
  }

  it('shows an offer ID as {offerId} in the name and the address', async () => {
    await globalThis.fetch('http://localhost:8080/api/v1/offers/zzmarkerABC_-1/booking-link', {
      method: 'POST',
      headers: { 'X-Correlation-Id': CORRELATION_ID },
    });
    await settle();

    const [span] = spans.getFinishedSpans();
    expect(span.name).toBe('POST /api/v1/offers/{offerId}/booking-link');
    expect(span.attributes['url.full']).toBe(
      'http://localhost:8080/api/v1/offers/{offerId}/booking-link',
    );
    expect(everyText(span)).not.toContain('zzmarker');
  });

  it('keeps typed text and offer IDs out of a call that fails', async () => {
    await service.stop();
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch');
      }),
    );
    spans = new InMemorySpanExporter();
    service.start(CONFIG, spans, new SimpleSpanProcessor({ exporter: spans }));

    await expect(
      globalThis.fetch('http://localhost:8080/api/v1/airports?query=zzmarker', { headers: {} }),
    ).rejects.toThrow('Failed to fetch');
    await expect(
      globalThis.fetch('http://localhost:8080/api/v1/offers/zzmarker/booking-link', {
        method: 'POST',
        headers: {},
      }),
    ).rejects.toThrow('Failed to fetch');
    await settle();

    const finished = spans.getFinishedSpans();
    expect(finished.map((span) => span.name)).toEqual([
      'GET /api/v1/airports',
      'POST /api/v1/offers/{offerId}/booking-link',
    ]);
    finished.forEach((span) => expect(everyText(span)).not.toContain('zzmarker'));
  });

  it('does not trace its own exports to the Collector', async () => {
    await globalThis.fetch(CONFIG.otlpTracesUrl, { method: 'POST', headers: {} });
    await settle();

    expect(spans.getFinishedSpans()).toHaveLength(0);
    expect(sentHeaders.get(CONFIG.otlpTracesUrl)?.get('traceparent')).toBeNull();
  });
});

describe('SafeExporter', () => {
  it('swallows an exporter that throws and reports a failed export', () => {
    const debug = vi.spyOn(console, 'debug').mockImplementation(() => undefined);
    const throwing: SpanExporter = {
      export: () => {
        throw new Error('Collector unreachable');
      },
      shutdown: () => Promise.resolve(),
    };
    const results: ExportResultCode[] = [];

    expect(() =>
      new SafeExporter(throwing).export([], (result) => results.push(result.code)),
    ).not.toThrow();
    expect(results).toEqual([ExportResultCode.FAILED]);
    expect(debug).toHaveBeenCalled();
  });

  it('passes a failed result through and logs it at debug level only', () => {
    const debug = vi.spyOn(console, 'debug').mockImplementation(() => undefined);
    const error = vi.spyOn(console, 'error');
    const failing: SpanExporter = {
      export: (_spans, callback) =>
        callback({ code: ExportResultCode.FAILED, error: new Error('503') }),
      shutdown: () => Promise.resolve(),
    };
    const results: ExportResultCode[] = [];

    new SafeExporter(failing).export([], (result) => results.push(result.code));

    expect(results).toEqual([ExportResultCode.FAILED]);
    expect(debug).toHaveBeenCalledWith('Span export failed', expect.any(Error));
    expect(error).not.toHaveBeenCalled();
  });

  it('a starting failure never throws to the page', () => {
    const debug = vi.spyOn(console, 'debug').mockImplementation(() => undefined);
    const service = new TelemetryService();

    expect(() => service.start({ apiBaseUrl: 'not a url', otlpTracesUrl: 'x' })).not.toThrow();
    expect(debug).toHaveBeenCalledWith('Telemetry could not start', expect.anything());
  });
});
