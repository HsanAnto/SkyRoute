import { BrowserContext, expect, Page, Route, test as base } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { contractCheck } from '../../src/testing/contract';

export { expect };

/** The address of the stand-in's booking links. The test answers in its place, so no provider site is ever opened. */
const PROVIDER_SITE = 'https://www.example.com';
const CONTRACT = join(__dirname, '../../../contracts/openapi/public-search.yaml');

/** The two addresses of `config.json`. */
interface Addresses {
  readonly apiBaseUrl: string;
  readonly otlpTracesUrl: string;
}

interface FailingAnswer {
  readonly status: number;
  readonly schema: 'Problem' | 'SearchResult' | 'BookingLink' | null;
  readonly body: unknown;
}

/** The API as this test wants it to fail; every other call goes to the real services. */
export class Api {
  readonly failing: string[] = [];
  private readonly replaced: ((url: URL) => boolean)[] = [];

  constructor(
    private readonly context: BrowserContext,
    private readonly addresses: Addresses,
    private readonly origin: string,
    private readonly check: (schema: string, value: unknown) => string[],
  ) {}

  /** Answers every call to this path in place of the gateway. The answer must follow the contract. */
  async answer(path: RegExp, { status, schema, body }: FailingAnswer): Promise<void> {
    if (schema) {
      expect(this.check(schema, body), 'the invented answer follows the contract').toEqual([]);
    }
    await this.replace(path, (route) =>
      route.fulfill({
        status,
        headers: {
          ...this.corsHeaders(),
          'X-Correlation-Id': route.request().headers()['x-correlation-id'] ?? '',
        },
        contentType: status < 400 ? 'application/json' : 'application/problem+json',
        body: JSON.stringify(body),
      }),
    );
  }

  /** Nothing listens at this path. */
  async cut(path: RegExp): Promise<void> {
    await this.replace(path, (route) => route.abort('connectionrefused'));
  }

  /** The call is received and never answered. */
  async keepWaiting(path: RegExp): Promise<void> {
    await this.replace(path, () => Promise.resolve());
  }

  /** From now on the real services answer again. */
  async giveBack(): Promise<void> {
    for (const isCall of this.replaced.splice(0)) {
      await this.context.unroute(isCall);
    }
  }

  private async replace(path: RegExp, answer: (route: Route) => Promise<void>): Promise<void> {
    const isCall = (url: URL) =>
      url.origin === new URL(this.addresses.apiBaseUrl).origin && path.test(url.pathname);
    this.replaced.push(isCall);
    await this.context.route(isCall, async (route) => {
      if (route.request().method() === 'OPTIONS') {
        await route.fulfill({ status: 200, headers: this.corsHeaders() });
        return;
      }
      this.failing.push(route.request().url());
      await answer(route);
    });
  }

  private corsHeaders(): Record<string, string> {
    return {
      'Access-Control-Allow-Origin': this.origin,
      'Access-Control-Allow-Methods': 'GET,POST',
      'Access-Control-Allow-Headers': 'content-type,x-correlation-id,traceparent',
      'Access-Control-Expose-Headers': 'X-Correlation-Id',
    };
  }
}

interface WorkerParts {
  readonly addresses: Addresses;
}

interface TestParts {
  readonly api: Api;
  /** The origins the browser contacted. */
  readonly contacted: Set<string>;
  readonly origin: string;
}

/**
 * Every test gets a browser that cannot leave the machine: the frontend, the gateway and the Collector are let
 * through, the provider's site is answered here, and any other address is stopped and fails the test (NFR9.12). An
 * error in the browser's console, an exception of a page or anything blocked by the content policy fails it too
 * (NFR15.3).
 */
export const test = base.extend<TestParts & { guard: void }, WorkerParts>({
  addresses: [
    async ({ playwright }, use, workerInfo) => {
      const { baseURL } = workerInfo.project.use;
      const request = await playwright.request.newContext({ baseURL });
      const answer = await request.get('/config.json');
      expect(answer.ok(), `the frontend answers at ${baseURL}: is the stack running?`).toBe(true);
      await use((await answer.json()) as Addresses);
      await request.dispose();
    },
    { scope: 'worker' },
  ],

  origin: async ({ baseURL }, use) => use(new URL(baseURL ?? '').origin),

  contacted: async ({ context }, use) => {
    const origins = new Set<string>();
    context.on('request', (request) => origins.add(new URL(request.url()).origin));
    await use(origins);
  },

  api: async ({ context, addresses, origin }, use) =>
    use(new Api(context, addresses, origin, contractCheck(readFileSync(CONTRACT, 'utf8')))),

  guard: [
    async ({ context, addresses, origin, api }, use) => {
      const problems: string[] = [];
      const allowed = new Set([
        origin,
        new URL(addresses.apiBaseUrl).origin,
        new URL(addresses.otlpTracesUrl).origin,
      ]);
      // Set on the context, so it also holds for a tab opened by a press. Routes of the test itself come first.
      await context.route(
        () => true,
        async (route) => {
          const url = new URL(route.request().url());
          if (allowed.has(url.origin)) {
            await route.fallback();
          } else if (url.origin === PROVIDER_SITE) {
            if (await route.request().headerValue('referer')) {
              problems.push('the provider was told which address it was opened from');
            }
            await route.fulfill({ contentType: 'text/html', body: PROVIDER_PAGE });
          } else {
            problems.push(`an outside address was asked for: ${url.origin}`);
            await route.abort('blockedbyclient');
          }
        },
      );
      await context.addInitScript(() => {
        document.addEventListener('securitypolicyviolation', (event) =>
          console.error(`blocked by the content policy: ${event.violatedDirective}`),
        );
      });
      context.on('weberror', (error) => problems.push(`exception: ${error.error().message}`));
      context.on('console', (message) => {
        const { url } = message.location();
        if (message.type() !== 'error' || isExpected(message.text(), url, api.failing)) {
          return;
        }
        problems.push(`console: ${message.text()} (${url})`);
      });

      await use();

      expect(problems).toEqual([]);
    },
    { auto: true },
  ],
});

/**
 * The browser's own line for an address where this test gave the failing answer; the browser always writes it. Firefox
 * names the address in the text.
 */
function isExpected(text: string, url: string, failing: readonly string[]): boolean {
  return /^Failed to load resource/.test(text)
    ? failing.includes(url)
    : /Cross-Origin Request Blocked: .*CORS request did not succeed/.test(text) &&
        failing.some((address) => text.includes(` ${address}. `));
}

/** Says what the provider's page can learn: whether it reaches the SkyRoute tab, and where it was opened from. */
const PROVIDER_PAGE = `<!doctype html>
<title>Provider</title>
<h1>Answered by the test</h1>
<p data-testid="opener"></p>
<p data-testid="referrer"></p>
<script>
  document.querySelector('[data-testid=opener]').textContent = String(window.opener);
  document.querySelector('[data-testid=referrer]').textContent = JSON.stringify(document.referrer);
</script>`;

/** A provider's page as it was opened: without a way back to SkyRoute, and without knowing its address. */
export async function expectSeparateFromSkyRoute(tab: Page): Promise<void> {
  await expect(tab.getByTestId('opener')).toHaveText('null');
  await expect(tab.getByTestId('referrer')).toHaveText('""');
}
