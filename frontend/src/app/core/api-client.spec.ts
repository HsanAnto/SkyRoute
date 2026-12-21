import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  API_TIMEOUT_MS,
  ApiClient,
  ApiError,
  ApiResponse,
  CORRELATION_ID_FACTORY,
} from './api-client';
import { RUNTIME_CONFIG } from './runtime-config';

const GATEWAY = 'http://localhost:8080';
const SENT_IDS = ['11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222'];
const ECHOED_ID = '7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21';

describe('CORRELATION_ID_FACTORY', () => {
  it('creates a different lowercase UUID v4 on every call by default', () => {
    TestBed.configureTestingModule({});
    const newId = TestBed.inject(CORRELATION_ID_FACTORY);

    const first = newId();
    const second = newId();

    expect(first).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(second).not.toBe(first);
  });
});

describe('ApiClient', () => {
  let client: ApiClient;
  let http: HttpTestingController;

  beforeEach(() => {
    let next = 0;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: RUNTIME_CONFIG,
          useValue: { apiBaseUrl: GATEWAY, otlpTracesUrl: 'http://localhost:4318/v1/traces' },
        },
        { provide: CORRELATION_ID_FACTORY, useValue: () => SENT_IDS[next++] },
      ],
    });
    client = TestBed.inject(ApiClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  function call(): { result: ApiResponse<unknown>[]; errors: ApiError[] } {
    const outcome = { result: [] as ApiResponse<unknown>[], errors: [] as ApiError[] };
    client.post('/api/v1/searches', { origin: 'BOG' }).subscribe({
      next: (value) => outcome.result.push(value),
      error: (error: ApiError) => outcome.errors.push(error),
    });
    return outcome;
  }

  it('sends a new correlation ID with every call', () => {
    call();
    call();

    const requests = http.match(`${GATEWAY}/api/v1/searches`);
    expect(requests.map((r) => r.request.headers.get('X-Correlation-Id'))).toEqual(SENT_IDS);
    requests.forEach((r) => r.flush({}));
  });

  it('reads the correlation ID echoed by the gateway', () => {
    const outcome = call();

    http
      .expectOne(`${GATEWAY}/api/v1/searches`)
      .flush({ searchId: 's' }, { headers: { 'X-Correlation-Id': ECHOED_ID.toUpperCase() } });

    expect(outcome.result).toEqual([{ body: { searchId: 's' }, correlationId: ECHOED_ID }]);
  });

  it.each([
    [503, '/problems/no-provider-available'],
    [503, '/problems/service-unavailable'],
    [504, '/problems/upstream-timeout'],
  ])('maps a %i %s Problem to an error carrying the correlation ID', (status, type) => {
    const outcome = call();

    http
      .expectOne(`${GATEWAY}/api/v1/searches`)
      .flush(
        { type, title: 't', status, correlationId: ECHOED_ID },
        { status, statusText: 'x', headers: { 'X-Correlation-Id': ECHOED_ID } },
      );

    expect(outcome.errors).toHaveLength(1);
    expect(outcome.errors[0]).toBeInstanceOf(ApiError);
    expect(outcome.errors[0]).toMatchObject({
      kind: 'problem',
      status,
      correlationId: ECHOED_ID,
      problemType: type,
    });
  });

  it('maps a network error to an error carrying the ID it sent', () => {
    const outcome = call();

    http.expectOne(`${GATEWAY}/api/v1/searches`).error(new ProgressEvent('error'), { status: 0 });

    expect(outcome.errors[0]).toMatchObject({
      kind: 'network',
      status: null,
      correlationId: SENT_IDS[0],
    });
  });

  it('aborts after 10 seconds with an error carrying the ID it sent', () => {
    vi.useFakeTimers();
    const outcome = call();
    const request = http.expectOne(`${GATEWAY}/api/v1/searches`);

    vi.advanceTimersByTime(API_TIMEOUT_MS - 1);
    expect(outcome.errors).toHaveLength(0);

    vi.advanceTimersByTime(1);
    expect(outcome.errors[0]).toMatchObject({ kind: 'timeout', correlationId: SENT_IDS[0] });
    expect(request.cancelled).toBe(true);
  });
});
