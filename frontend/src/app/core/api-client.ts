import { HttpClient, HttpErrorResponse, HttpHeaders, HttpResponse } from '@angular/common/http';
import { Injectable, InjectionToken, inject } from '@angular/core';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { RUNTIME_CONFIG } from './runtime-config';

export const CORRELATION_HEADER = 'X-Correlation-Id';

/** Browser to gateway budget (total time). The gateway answers within 5 s, so this only fires on a lost network. */
export const API_TIMEOUT_MS = 10_000;

/** Creates the correlation ID of one call: a lowercase UUID v4 (C8). Replaceable in tests. */
export const CORRELATION_ID_FACTORY = new InjectionToken<() => string>('CORRELATION_ID_FACTORY', {
  providedIn: 'root',
  factory: () => () => globalThis.crypto.randomUUID().toLowerCase(),
});

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export type ApiErrorKind = 'problem' | 'network' | 'timeout';

/** Any answer other than 200, a network failure or the 10 s abort; always carries a correlation ID. */
export class ApiError extends Error {
  constructor(
    readonly kind: ApiErrorKind,
    readonly status: number | null,
    readonly correlationId: string,
    readonly problemType: string | null = null,
  ) {
    super(
      `API call failed (${kind}${status === null ? '' : ` ${status}`}), correlation ID ${correlationId}`,
    );
    this.name = 'ApiError';
  }
}

/** A successful answer and the correlation ID the gateway echoed (or the one sent, if none came back). */
export interface ApiResponse<T> {
  readonly body: T;
  readonly correlationId: string;
}

/**
 * The only way the frontend calls api-gateway. Every call gets a new correlation ID; the trace context is added by
 * the fetch instrumentation of TelemetryService (BR2.1).
 */
@Injectable({ providedIn: 'root' })
export class ApiClient {
  private readonly http = inject(HttpClient);
  private readonly config = inject(RUNTIME_CONFIG);
  private readonly newCorrelationId = inject(CORRELATION_ID_FACTORY);

  post<T>(path: string, body: unknown): Observable<ApiResponse<T>> {
    const sentId = this.newCorrelationId();
    const headers = new HttpHeaders({
      'Content-Type': 'application/json',
      [CORRELATION_HEADER]: sentId,
    });
    return this.http
      .post<T>(`${this.config.apiBaseUrl}${path}`, body, { headers, observe: 'response' })
      .pipe(
        timeout({ first: API_TIMEOUT_MS }),
        map((response: HttpResponse<T>) => {
          const correlationId = echoedId(response.headers) ?? sentId;
          if (response.status !== 200 || response.body === null) {
            throw new ApiError('problem', response.status, correlationId);
          }
          return { body: response.body, correlationId };
        }),
        catchError((error: unknown) => throwError(() => toApiError(error, sentId))),
      );
  }
}

function echoedId(headers: HttpHeaders | null | undefined): string | null {
  const value = headers?.get(CORRELATION_HEADER);
  return value && UUID.test(value) ? value.toLowerCase() : null;
}

function toApiError(error: unknown, sentId: string): ApiError {
  if (error instanceof ApiError) {
    return error;
  }
  if (error instanceof TimeoutError) {
    return new ApiError('timeout', null, sentId);
  }
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return new ApiError('network', null, sentId);
    }
    const problem = error.error as { type?: unknown; correlationId?: unknown } | null;
    const bodyId =
      problem && typeof problem.correlationId === 'string' && UUID.test(problem.correlationId)
        ? problem.correlationId.toLowerCase()
        : null;
    const type = problem && typeof problem.type === 'string' ? problem.type : null;
    return new ApiError('problem', error.status, echoedId(error.headers) ?? bodyId ?? sentId, type);
  }
  return new ApiError('network', null, sentId);
}
