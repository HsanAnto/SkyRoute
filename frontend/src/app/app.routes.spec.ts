import { TestBed } from '@angular/core/testing';
import { Route, Router } from '@angular/router';
import { screen, waitFor } from '@testing-library/angular';
import { provideTestApi } from '../testing/api';
import { openPage } from '../testing/pages';
import { routes } from './app.routes';
import { FallbackPage } from './shared/fallback-page/fallback-page';

describe('routes', () => {
  const pages = routes.filter((route): route is Route & { path: string } => !!route.loadComponent);

  it('loads each of the two pages on its own', async () => {
    expect(pages.map(({ path }) => path)).toEqual(['', 'results']);
    expect(pages.every(({ component }) => component === undefined)).toBe(true);
  });

  it.each(['/', '/no-such-page', '/page-not-loaded'])(
    'opens the search page at %s',
    async (url) => {
      await openPage(url, routes, provideTestApi());

      expect(await screen.findByTestId('search-form')).toBeVisible();
      await waitFor(() => expect(document.title).toBe('SkyRoute - Search flights'));
      expect(TestBed.inject(Router).url).toBe('/');
    },
  );

  it('has the fallback page in the start files', () => {
    expect(routes.some(({ component }) => component === FallbackPage)).toBe(true);
  });
});
