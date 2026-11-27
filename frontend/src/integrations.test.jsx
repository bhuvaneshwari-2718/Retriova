import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, test, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ConnectedBrowser, ConnectedComparison, ConnectedDetails, IntegrationDetails, IntegrationHub } from './integrations';

const apps = [{ id: 'orders', name: 'Reference Orders', description: '', target: 'SAMPLE', baseUrl: 'http://sample-target:8081', connection: 'UNCHECKED' }];
const targets = [{ id: 'SAMPLE', baseUrl: apps[0].baseUrl, method: 'POST', requestPath: '/demo/orders/protected' }];
const profiles = ['unsafe', 'protected'].map(mode => ({
  id: mode, name: mode === 'unsafe' ? 'Unsafe demo' : 'Protected order', path: '/demo/orders/' + mode,
  method: 'POST', requestJson: '{"sku":"SIGNAL","quantity":1}', testLabel: '', keyHeader: 'Idempotency-Key',
}));
const result = mode => ({ id: mode + '-result', integrationId: 'orders', integrationName: apps[0].name,
  profileName: profiles.find(p => p.id === mode).name, scenario: 'RETRY', mode: mode.toUpperCase(),
  execution: 'PASSED', verification: 'VERIFIED', attempts: 2, durationMs: 63, createdAt: '2026-01-01T00:00:00Z',
  expectedRecords: mode === 'unsafe' ? 2 : 1, verifiedRecords: mode === 'unsafe' ? 2 : 1,
  evidence: { verifiedOrderIds: mode === 'unsafe' ? [1, 2] : [3], sameResponse: false, retryKey: 'generated',
    timelineAvailable: true, explanation: 'Verified against the target database',
    requests: [{ number: 1, status: 201, durationMs: 28, outcome: 'RESPONSE_LOST', orderId: 3 }] } });
const reply = (data, status = 200) => new Response(JSON.stringify(data), { status });
function mount(element, path = '/') {
  return render(<MemoryRouter initialEntries={[path]}><Routes><Route path="*" element={element}/>
    <Route path="/integrations/:id" element={<IntegrationDetails/>}/>
    <Route path="/connected-runs/:id" element={<ConnectedDetails/>}/></Routes></MemoryRouter>);
}
function serve(path, init) {
  if (path === '/api/integrations' && init.method === 'GET') return reply(apps);
  if (path === '/api/integration-targets') return reply(targets);
  if (path === '/api/integrations/orders') return reply(apps[0]);
  if (path === '/api/integrations/orders/profiles') return reply(profiles);
  if (path.endsWith('/timeline')) return reply([{ sequence: 1, type: 'VERIFICATION', status: 200, orderId: 3, attempt: 2,
    at: '2026-01-01T00:00:00Z', elapsedMs: 25, message: 'Target returned record IDs [3]' }]);
  if (path === '/api/connected-runs/protected-result') return reply(result('protected'));
  throw new Error('Unexpected request at ' + path);
}

afterEach(() => { cleanup(); localStorage.clear(); vi.unstubAllGlobals(); });

test('registers an application using the displayed approved origin', async () => {
  const fetch = vi.fn(async (path, init) => path === '/api/integrations' && init.method === 'POST' ?
    reply(apps[0], 201) : serve(path, init));
  vi.stubGlobal('fetch', fetch);
  mount(<IntegrationHub/>);
  fireEvent.click(screen.getByRole('button', { name: 'Add application' }));
  const name = await screen.findByLabelText('Application name');
  fireEvent.change(name, { target: { value: 'My approved app' } });
  fireEvent.click(screen.getByRole('button', { name: 'Register application' }));
  await screen.findByRole('heading', { name: 'Reference Orders' });
  const submitted = fetch.mock.calls.find(([path, init]) => path === '/api/integrations' && init.method === 'POST');
  expect(JSON.parse(submitted[1].body)).toEqual({ name: 'My approved app', description: '', target: 'SAMPLE', baseUrl: apps[0].baseUrl });
});

test('shows an unreachable probe and recovers on a successful repeat', async () => {
  let probes = 0;
  vi.stubGlobal('fetch', vi.fn(async (path, init) => path.endsWith('/connection') ?
    reply({ ...apps[0], connection: ++probes === 1 ? 'UNREACHABLE' : 'CONNECTED' }) : serve(path, init)));
  mount(null, '/integrations/orders');
  fireEvent.click(await screen.findByRole('button', { name: 'Test connection' }));
  expect((await screen.findByRole('alert')).textContent).toContain('Unreachable');
  fireEvent.click(screen.getByRole('button', { name: 'Test connection' }));
  await screen.findByText('Connection verified');
  await screen.findByText('connected', { exact: true });
});

test('validates profile JSON before saving and opens actual run evidence', async () => {
  const fetch = vi.fn(async (path, init) => path.endsWith('/protected/runs') ?
    reply(result('protected'), 201) : serve(path, init));
  vi.stubGlobal('fetch', fetch);
  mount(null, '/integrations/orders');
  const add = await screen.findByRole('button', { name: 'Add profile' });
  await waitFor(() => expect(add.disabled).toBe(false));
  fireEvent.click(add);
  fireEvent.change(screen.getByLabelText('Profile name'), { target: { value: 'Invalid input' } });
  fireEvent.change(screen.getByLabelText('Request JSON'), { target: { value: '[]' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save profile' }));
  await screen.findByText('Enter one valid JSON object for the request body.');
  expect(fetch.mock.calls.some(([, init]) => init.method === 'POST')).toBe(false);
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
  fireEvent.change(screen.getByLabelText('Test profile'), { target: { value: 'protected' } });
  fireEvent.click(screen.getByRole('button', { name: 'Run connected test' }));
  await screen.findByText('Target returned record IDs [3]');
  await screen.findByText('Response loss simulated');
});

test('compares verified results for two distinct saved profiles', async () => {
  vi.stubGlobal('fetch', vi.fn(async (path, init) => path.endsWith('/runs') ?
    reply(result(path.includes('/unsafe/') ? 'unsafe' : 'protected')) : serve(path, init)));
  mount(<ConnectedComparison/>);
  fireEvent.click(await screen.findByRole('button', { name: 'Run connected comparison' }));
  const links = await screen.findAllByRole('link', { name: 'Inspect evidence' });
  expect(links.map(item => item.getAttribute('href'))).toEqual(['/connected-runs/unsafe-result', '/connected-runs/protected-result']);
  const unsafe = links[0].closest('section');
  expect(within(unsafe).getByText('Observed records').nextElementSibling.textContent).toBe('2');
});

test('filters connected history by the integration and uses the returned rows', async () => {
  const fetch = vi.fn(async (path, init) => path.startsWith('/api/connected-runs?') ?
    reply(path.includes('integration=orders') ? [result('protected')] : []) : serve(path, init));
  vi.stubGlobal('fetch', fetch);
  mount(<ConnectedBrowser/>);
  fireEvent.change(await screen.findByLabelText('Application'), { target: { value: 'orders' } });
  await screen.findByText('Protected order', { exact: false });
  expect(fetch.mock.calls.some(([path]) => path.includes('integration=orders'))).toBe(true);
});
