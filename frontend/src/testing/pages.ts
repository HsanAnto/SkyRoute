import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { EnvironmentProviders, Provider } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, RouterOutlet, Routes } from '@angular/router';
import { render } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { GOOD_PARAMS } from './search-form';

export const GOOD_SEARCH = `?${new URLSearchParams(GOOD_PARAMS)}`;

/** Opens an address of the application with these pages, as a browser would open it first. */
export async function openPage(
  url: string,
  routes: Routes,
  providers: (Provider | EnvironmentProviders)[],
) {
  const user = userEvent.setup();
  const view = await render('<router-outlet />', {
    imports: [RouterOutlet],
    providers: [provideRouter(routes), provideLocationMocks(), ...providers],
  });
  const router = TestBed.inject(Router);
  const location = TestBed.inject(Location);
  await router.navigateByUrl(url);
  await view.fixture.whenStable();
  return { user, view, router, location };
}
