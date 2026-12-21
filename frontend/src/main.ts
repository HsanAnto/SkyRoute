import { bootstrapApplication } from '@angular/platform-browser';
import { AppShell } from './app/app';
import { appConfig } from './app/app.config';
import { loadRuntimeConfig } from './app/core/runtime-config';

loadRuntimeConfig()
  .then((runtimeConfig) => bootstrapApplication(AppShell, appConfig(runtimeConfig)))
  .catch((err) => console.error(err));
