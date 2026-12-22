import { join } from 'node:path';
import { requireStandIn } from './mode-check';

/** Runs before any test of any project. */
export default function globalSetup(): void {
  requireStandIn(join(__dirname, '..', '..', '..'));
}
