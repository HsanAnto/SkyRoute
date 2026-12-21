import { InjectionToken } from '@angular/core';

/**
 * Settings read at start from `/config.json`. The container entrypoint writes that file from environment variables,
 * so one image serves every environment.
 */
export interface RuntimeConfig {
  /** Origin of api-gateway, for example `http://localhost:8080`. Trace context is propagated only to it. */
  readonly apiBaseUrl: string;
  /** OTLP HTTP traces endpoint of the Collector, for example `http://localhost:4318/v1/traces`. */
  readonly otlpTracesUrl: string;
}

export const RUNTIME_CONFIG = new InjectionToken<RuntimeConfig>('RUNTIME_CONFIG');

/** Local defaults, used when `/config.json` cannot be read (for example by `ng serve` without the file). */
export const LOCAL_DEFAULTS: RuntimeConfig = {
  apiBaseUrl: 'http://localhost:8080',
  otlpTracesUrl: 'http://localhost:4318/v1/traces',
};

/** Reads `/config.json`; any missing or invalid value falls back to the local default. */
export async function loadRuntimeConfig(
  fetchFn: typeof fetch = (input, init) => globalThis.fetch(input, init),
): Promise<RuntimeConfig> {
  try {
    const response = await fetchFn('/config.json', { cache: 'no-store' });
    if (!response.ok) {
      return LOCAL_DEFAULTS;
    }
    const raw = (await response.json()) as Partial<RuntimeConfig>;
    return {
      apiBaseUrl: validUrl(raw.apiBaseUrl) ?? LOCAL_DEFAULTS.apiBaseUrl,
      otlpTracesUrl: validUrl(raw.otlpTracesUrl) ?? LOCAL_DEFAULTS.otlpTracesUrl,
    };
  } catch {
    return LOCAL_DEFAULTS;
  }
}

function validUrl(value: unknown): string | undefined {
  if (typeof value !== 'string' || value.length === 0) {
    return undefined;
  }
  try {
    const url = new URL(value);
    return url.protocol === 'http:' || url.protocol === 'https:'
      ? value.replace(/\/$/, '')
      : undefined;
  } catch {
    return undefined;
  }
}
