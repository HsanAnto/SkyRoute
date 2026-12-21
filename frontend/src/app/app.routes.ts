import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    title: 'SkyRoute - Skeleton check',
    loadComponent: () =>
      import('./skeleton-check/skeleton-check-page').then((m) => m.SkeletonCheckPage),
  },
  { path: '**', redirectTo: '' },
];
