import { Routes } from '@angular/router';
import { fallbackRoute } from './shared/fallback-page/fallback-page';

/** Each page is a part of its own (NFR1.6). */
export const routes: Routes = [
  {
    path: '',
    title: 'SkyRoute - Search flights',
    loadComponent: () => import('./search/search-page/search-page').then((m) => m.SearchPage),
  },
  {
    path: 'results',
    title: 'SkyRoute - Flights',
    loadComponent: () => import('./results/results-page/results-page').then((m) => m.ResultsPage),
  },
  fallbackRoute,
  { path: '**', redirectTo: '' },
];
