import { provideHttpClient, withFetch } from '@angular/common/http';
import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideRouter } from '@angular/router';
import { routes } from './app.routes';
import { RUNTIME_CONFIG, RuntimeConfig } from './core/runtime-config';
import { TelemetryService } from './core/telemetry.service';

/** Application providers; the runtime configuration is read from `/config.json` before bootstrap (main.ts). */
export function appConfig(runtimeConfig: RuntimeConfig): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      provideRouter(routes),
      // Fetch backend: the fetch instrumentation of TelemetryService traces every API call.
      provideHttpClient(withFetch()),
      { provide: RUNTIME_CONFIG, useValue: runtimeConfig },
      provideAppInitializer(() => inject(TelemetryService).start(inject(RUNTIME_CONFIG))),
    ],
  };
}
