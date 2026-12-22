import { DOCUMENT, Location } from '@angular/common';
import { Component } from '@angular/core';
import { provideRouter, Router, withNavigationErrorHandler } from '@angular/router';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { fallbackRoute, FallbackPage, showFallbackPage } from './fallback-page';

@Component({ selector: 'sr-home', template: `<p>Home</p>` })
class Home {}

@Component({ selector: 'sr-results', template: `<p>Results</p>` })
class Results {}

async function open(address: string, results: () => Promise<typeof Results>) {
  const view = await render('<router-outlet />', {
    imports: [(await import('@angular/router')).RouterOutlet],
    providers: [
      provideRouter(
        [
          { path: '', pathMatch: 'full', component: Home },
          { path: 'results', loadComponent: results },
          fallbackRoute,
          { path: '**', redirectTo: '' },
        ],
        withNavigationErrorHandler(showFallbackPage),
      ),
    ],
  });
  const router = view.fixture.debugElement.injector.get(Router);
  const location = view.fixture.debugElement.injector.get(Location);
  await router.navigateByUrl(address);
  await view.fixture.whenStable();
  return { router, location, view };
}

const failing = () =>
  Promise.reject<typeof Results>(new TypeError('Failed to fetch dynamically imported module'));

describe('FallbackPage', () => {
  it('takes the place of a page that does not load and keeps its address', async () => {
    const { location } = await open('/results?from=BOG&to=MAD', failing);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'We could not reach any flight site right now. Try again in a minute.',
    );
    expect(screen.queryByText(/Reference/)).toBeNull();
    expect(location.path()).toBe('/results?from=BOG&to=MAD');
  });

  it('is not shown when the page loads', async () => {
    await open('/results', () => Promise.resolve(Results));

    expect(await screen.findByText('Results')).toBeVisible();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('leaves the way to the other pages open', async () => {
    const { router, view } = await open('/results?from=BOG', failing);

    await router.navigateByUrl('/');
    await view.fixture.whenStable();

    expect(await screen.findByText('Home')).toBeVisible();
  });

  it('cannot be opened by hand', async () => {
    await open('/page-not-loaded', failing);

    expect(await screen.findByText('Home')).toBeVisible();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('opens the same address anew from the server on "Try again"', async () => {
    const reload = vi.fn();
    const page = new Proxy(document, {
      get: (target, name) => {
        const value = Reflect.get(target, name, target);
        return name === 'location'
          ? { reload }
          : typeof value === 'function'
            ? value.bind(target)
            : value;
      },
    });
    await render(FallbackPage, {
      configureTestBed: (testBed) =>
        testBed.overrideComponent(FallbackPage, {
          set: { providers: [{ provide: DOCUMENT, useValue: page }] },
        }),
    });

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));

    expect(reload).toHaveBeenCalledOnce();
  });
});
