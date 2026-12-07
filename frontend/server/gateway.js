const ROUTES = /^(session|products|dashboard|orders|demo|requests|integration-targets|connected-overview|experiments(?:\/[-a-f0-9]{36}(?:\/timeline)?)?|connected-runs(?:\/[-a-f0-9]{36}(?:\/timeline)?)?|integrations(?:\/sample|\/[-a-f0-9]{36}(?:\/connection|\/profiles(?:\/[-a-f0-9]{36}(?:\/runs)?)?)?)?)$/;
const BODY_LIMIT = 16_384;
const RESPONSE_LIMIT = 1_048_576;
const METHODS = new Set(['GET', 'HEAD', 'POST', 'PUT', 'DELETE']);

function problem(status, detail) {
  return Response.json({ status, detail }, {
    status, headers: { 'Cache-Control': 'no-store', 'Content-Type': 'application/problem+json' },
  });
}

class SizeLimit extends Error {}

async function limited(stream, limit) {
  if (!stream) return undefined;
  const reader = stream.getReader();
  const chunks = [];
  let size = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) return Buffer.concat(chunks, size);
      size += value.byteLength;
      if (size > limit) throw new SizeLimit();
      chunks.push(value);
    }
  } finally {
    // Cancel unread bytes after a limit violation.
    await reader.cancel().catch(() => {});
    reader.releaseLock();
  }
}

export async function proxy(request, env, send) {
  const incoming = new URL(request.url);
  // The platform supplies the rewrite parameter. The pathname fallback also
  // supports adapters that preserve the original route in Request.url.
  const route = incoming.pathname === '/api/retriova'
    ? incoming.searchParams.get('__route') ?? '' : incoming.pathname.slice('/api/'.length);
  if (!incoming.pathname.startsWith('/api/') || !ROUTES.test(route)) return problem(404, 'API route not found.');
  if (!METHODS.has(request.method)) return problem(405, 'Method not allowed.');
  try {
    if (!env.RETRIOVA_ORIGIN) return problem(503, 'The demo gateway requires configuration.');
    const origin = new URL(env.RETRIOVA_ORIGIN);
    const key = env.RETRIOVA_GATEWAY_SECRET;
    if (origin.protocol !== 'https:' || origin.username || origin.password || origin.pathname !== '/'
        || origin.search || origin.hash || !/^[a-fA-F0-9]{64}$/.test(key ?? '')) {
      return problem(503, 'The demo gateway requires configuration.');
    }
    const url = new URL('/api/' + route, origin);
    for (const [name, value] of incoming.searchParams) {
      if (['limit', 'offset', 'integration', 'simulateTimeout'].includes(name)) url.searchParams.append(name, value);
    }
    const headers = new Headers({ 'X-Retriova-Gateway': key });
    // Allow the single application cookie rather than forwarding platform cookies.
    const cookie = request.headers.get('cookie')?.split(';').map(value => value.trim())
      .find(value => /^__Host-retriova=[A-Za-z0-9._-]+$/.test(value));
    if (cookie) headers.set('Cookie', cookie);
    for (const name of ['Content-Type', 'Idempotency-Key', 'X-Lab-Workspace', 'Sec-Fetch-Site']) {
      const value = request.headers.get(name);
      if (value) headers.set(name, value);
    }
    let body;
    try {
      if (Number(request.headers.get('content-length')) > BODY_LIMIT) throw new SizeLimit();
      body = await limited(request.body, BODY_LIMIT);
    } catch (error) {
      return error instanceof SizeLimit ? problem(413, 'Request exceeds the public demo body limit.')
        : problem(400, 'The request body could not be read.');
    }
    const upstream = await send(url, { method: request.method, headers, body,
      redirect: 'error', signal: AbortSignal.timeout(25_000) });
    const outgoing = new Headers({ 'Cache-Control': 'no-store' });
    for (const name of ['Content-Type', 'Retry-After']) {
      const value = upstream.headers.get(name);
      if (value) outgoing.set(name, value);
    }
    for (const value of upstream.headers.getSetCookie()) {
      if (value.startsWith('__Host-retriova=')) outgoing.append('Set-Cookie', value);
    }
    const payload = await limited(upstream.body, RESPONSE_LIMIT);
    return new Response(payload, { status: upstream.status, headers: outgoing });
  } catch {
    return problem(502, 'The demo API is temporarily unavailable.');
  }
}
