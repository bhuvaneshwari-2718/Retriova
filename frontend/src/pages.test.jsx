import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, expect, test, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { Checkout, Comparison, Dashboard } from './pages';

const reply = (data, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { 'Content-Type': 'application/json' },
});
const mount = element => render(<MemoryRouter>{element}</MemoryRouter>);

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  localStorage.clear();
});

test('checkout retries with the same key and cart after a simulated timeout', async () => {
  const fetch = vi.fn()
    .mockResolvedValueOnce(reply([{ sku: 'SIGNAL', name: 'Signal Keyboard', description: 'Mechanical', priceCents: 8900 }]))
    .mockResolvedValueOnce(reply({ detail: 'Simulated timeout after commit' }, 504))
    .mockResolvedValueOnce(reply({ id: 91, replayed: true }));
  vi.stubGlobal('fetch', fetch);
  mount(<Checkout/>);
  fireEvent.click(await screen.findByLabelText('Simulate a timeout after commit'));
  fireEvent.click(screen.getByRole('button', { name: 'Place simulated order' }));
  expect((await screen.findByRole('alert')).textContent).toContain('Simulated timeout after commit');
  fireEvent.click(screen.getByRole('button', { name: 'Retry same request' }));
  await screen.findByText('Recovered original order #91');

  const first = fetch.mock.calls[1];
  const second = fetch.mock.calls[2];
  expect(first[0]).toBe('/api/orders?simulateTimeout=true');
  expect(first[1].headers['Idempotency-Key']).toMatch(/^[0-9a-f-]{36}$/);
  expect(second).toEqual(first);
});

test('comparison renders the count returned by each independent experiment', async () => {
  const fetch = vi.fn(async (_path, init) => {
    const input = JSON.parse(init.body);
    const unsafe = input.mode === 'UNSAFE';
    return reply({ ...input, id: unsafe ? 'unsafe-run' : 'protected-run', state: 'PASSED',
      attempts: 2, recordedOrders: unsafe ? 2 : 1, prevented: unsafe ? 0 : 1, durationMs: 5 }, 201);
  });
  vi.stubGlobal('fetch', fetch);
  mount(<Comparison/>);
  fireEvent.click(screen.getByRole('button', { name: 'Run comparison' }));
  const links = await screen.findAllByRole('link', { name: 'Inspect results' });
  expect(links.map(link => link.getAttribute('href'))).toEqual(['/history/unsafe-run', '/history/protected-run']);
  const unsafe = screen.getByRole('heading', { name: 'Before the fix' }).closest('section');
  const protectedRun = screen.getByRole('heading', { name: 'After the fix' }).closest('section');
  expect(within(unsafe).getByText('Committed orders').nextElementSibling.textContent).toBe('2');
  expect(within(protectedRun).getByText('Committed orders').nextElementSibling.textContent).toBe('1');
  expect(fetch.mock.calls.map(([, init]) => JSON.parse(init.body).mode)).toEqual(['UNSAFE', 'PROTECTED']);
});

test('dashboard reports stored statistics and offers a working retry on failure', async () => {
  const fetch = vi.fn(path => path === '/api/experiments' ? Promise.resolve(reply([])) :
    Promise.resolve(reply({ detail: 'Storage temporarily unavailable' }, 503)));
  vi.stubGlobal('fetch', fetch);
  mount(<Dashboard/>);
  await screen.findByText('No experiments yet');
  const retry = await screen.findAllByRole('button', { name: 'Try again' });
  fetch.mockResolvedValueOnce(reply({ total: 7, successful: 6, failed: 1, duplicates: 2, prevented: 3 }));
  fireEvent.click(retry[0]);
  const total = await screen.findByText('Total experiments');
  expect(total.previousElementSibling.textContent).toBe('7');
});
