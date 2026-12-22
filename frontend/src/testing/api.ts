import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIG } from '../app/core/runtime-config';

export const GATEWAY = 'http://localhost:8080';

/** Angular's test client in place of the network; `apiBaseUrl` is `GATEWAY`. */
export function provideTestApi() {
  return [
    provideHttpClient(),
    provideHttpClientTesting(),
    {
      provide: RUNTIME_CONFIG,
      useValue: { apiBaseUrl: GATEWAY, otlpTracesUrl: 'http://localhost:4318/v1/traces' },
    },
  ];
}

export function testApi(): HttpTestingController {
  return TestBed.inject(HttpTestingController);
}
