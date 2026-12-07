// @vitest-environment node
import { describe, expect, it, vi } from 'vitest';
import { proxy } from './gateway.js';

const origin = 'https://origin.example';
const env = { RETRIOVA_ORIGIN: origin, RETRIOVA_GATEWAY_SECRET: 'a'.repeat(64) };
const web = 'https://demo.example';

describe('Vercel gateway', () => {
  it('proxies a rewritten route and forwards only the visitor cookie and original API data', async () => {
    const upstream = vi.fn(async () => new Response(null, { status: 204, headers: [
      ['Set-Cookie', '__Host-retriova=id.sig; Secure; HttpOnly; Path=/; SameSite=Strict'],
      ['Set-Cookie', 'unrelated=private'],
    ] }));
    const request = new Request(web + '/api/retriova?__route=orders&simulateTimeout=true&url=https://unexpected.example', {
      method: 'POST', headers: { 'Cookie': 'provider=secret; __Host-retriova=id.sig_',
        'X-Retriova-Gateway': 'spoof', 'Idempotency-Key': 'cart', Authorization: 'Bearer browser-value' },
      body: '{"sku":"SIGNAL","quantity":1}',
    });
    const response = await proxy(request, env, upstream);
    const [url, options] = upstream.mock.calls[0];
    expect(url.href).toBe(origin + '/api/orders?simulateTimeout=true');
    expect(options.redirect).toBe('error');
    expect(options.headers.get('X-Retriova-Gateway')).toBe(env.RETRIOVA_GATEWAY_SECRET);
    expect(options.headers.get('Idempotency-Key')).toBe('cart');
    expect(options.headers.get('Cookie')).toBe('__Host-retriova=id.sig_');
    expect(options.headers.has('Authorization')).toBe(false);
    expect(options.body.toString()).toBe('{"sku":"SIGNAL","quantity":1}');
    expect(response.status).toBe(204);
    expect(response.headers.get('Cache-Control')).toBe('no-store');
    expect(response.headers.getSetCookie()).toEqual(['__Host-retriova=id.sig; Secure; HttpOnly; Path=/; SameSite=Strict']);
  });

  it('rejects unknown paths, unsupported methods, insecure origin configuration and oversized bodies', async () => {
    const upstream = vi.fn();
    expect((await proxy(new Request(web + '/api/retriova?__route=%2F%2Fmetadata.example'), env, upstream)).status).toBe(404);
    expect((await proxy(new Request(web + '/api/orders', { method: 'PATCH' }), env, upstream)).status).toBe(405);
    expect((await proxy(new Request(web + '/api/products'), { ...env, RETRIOVA_ORIGIN: 'http://origin.example' }, upstream)).status).toBe(503);
    expect((await proxy(new Request(web + '/api/orders', { method: 'POST', body: 'x'.repeat(16385) }), env, upstream)).status).toBe(413);
    expect(upstream).not.toHaveBeenCalled();
  });

  it('preserves known API errors and caps upstream response size without disclosing failures', async () => {
    const request = new Request(web + '/api/dashboard');
    const retry = await proxy(request, env, async () => Response.json({ detail: 'Busy' }, { status: 429, headers: { 'Retry-After': '5' } }));
    expect(retry.status).toBe(429);
    expect(retry.headers.get('Retry-After')).toBe('5');
    expect(await retry.json()).toEqual({ detail: 'Busy' });
    const large = await proxy(request, env, async () => new Response('x'.repeat(1048577)));
    expect(large.status).toBe(502);
    const failed = await proxy(request, env, async () => { throw new Error('private details'); });
    expect(await failed.text()).not.toContain('private details');
  });
});
