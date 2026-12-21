import { LOCAL_DEFAULTS, loadRuntimeConfig } from './runtime-config';

function answering(body: unknown, status = 200): typeof fetch {
  return vi.fn(
    async () => new Response(JSON.stringify(body), { status }),
  ) as unknown as typeof fetch;
}

describe('loadRuntimeConfig', () => {
  it('reads both URLs from /config.json', async () => {
    const config = await loadRuntimeConfig(
      answering({
        apiBaseUrl: 'http://gateway.local:8080/',
        otlpTracesUrl: 'http://collector.local:4318/v1/traces',
      }),
    );

    expect(config).toEqual({
      apiBaseUrl: 'http://gateway.local:8080',
      otlpTracesUrl: 'http://collector.local:4318/v1/traces',
    });
  });

  it('falls back to the local defaults when the file is missing or unreadable', async () => {
    expect(await loadRuntimeConfig(answering({}, 404))).toEqual(LOCAL_DEFAULTS);
    expect(
      await loadRuntimeConfig(
        vi.fn(async () => Promise.reject(new TypeError('offline'))) as unknown as typeof fetch,
      ),
    ).toEqual(LOCAL_DEFAULTS);
  });

  it('ignores values that are not http URLs', async () => {
    const config = await loadRuntimeConfig(
      answering({ apiBaseUrl: 'javascript:alert(1)', otlpTracesUrl: 42 }),
    );

    expect(config).toEqual(LOCAL_DEFAULTS);
  });
});
