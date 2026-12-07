import { useEffect, useState } from 'react';

function workspace() {
  let id = localStorage.getItem('retriova-workspace');
  if (!id) {
    id = crypto.randomUUID();
    localStorage.setItem('retriova-workspace', id);
  }
  return id;
}

let sessionRequest;

function initializeSession() {
  if (!sessionRequest) {
    sessionRequest = fetch('/api/session', { cache: 'no-store' })
      .finally(() => { sessionRequest = undefined; });
  }
  return sessionRequest;
}

export async function api(path, { method = 'GET', body, key, signal } = {}) {
  const headers = { 'X-Lab-Workspace': workspace() };
  if (body) headers['Content-Type'] = 'application/json';
  if (key) headers['Idempotency-Key'] = key;
  const send = () => fetch('/api' + path, { method, headers, body: body && JSON.stringify(body), signal });
  let response = await send();
  if (response.status === 428) {
    const session = await initializeSession();
    response = session.ok ? await send() : session.clone();
  }
  if (response.status === 204) return undefined;
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    throw Object.assign(new Error(problem.detail ?? `Request failed (HTTP ${response.status})`),
      { status: response.status });
  }
  return response.json();
}

export function useApi(path, revision = 0) {
  const [result, setResult] = useState({ loading: true });
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResult({ loading: true });
    api(path, { signal: controller.signal }).then(data => {
      if (!controller.signal.aborted) setResult({ data });
    }).catch(error => {
      if (!controller.signal.aborted) setResult({ error });
    });
    return () => controller.abort();
  }, [path, revision, retry]);
  return { ...result, reload: () => setRetry(value => value + 1) };
}
