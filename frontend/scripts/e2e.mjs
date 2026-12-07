import assert from 'node:assert/strict';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { chromium } from 'playwright';

const base = process.env.RETRIOVA_URL ?? 'http://localhost:8080';
const artifacts = process.env.RETRIOVA_ARTIFACTS ?? '.e2e';
const resume = process.argv.includes('--resume');
await mkdir(artifacts, { recursive: true });
const storage = join(artifacts, 'storage.json');
const report = join(artifacts, 'run.json');
const browser = await chromium.launch({
  executablePath: process.env.RETRIOVA_CHROMIUM || undefined,
  args: process.env.RETRIOVA_CHROMIUM ? ['--no-sandbox'] : [],
});
try {
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, storageState: resume ? storage : undefined });
  const page = await context.newPage();
  const clientErrors = [];
  page.on('pageerror', error => clientErrors.push(error.message));
  const heading = name => page.getByRole('heading', { name, exact: true });
  const button = name => page.getByRole('button', { name, exact: true });
  const link = name => page.getByRole('link', { name, exact: true });
  const fact = (scope, label) => scope.locator('dt').filter({ hasText: label }).locator('+ dd');
  const navbar = () => page.getByRole('navigation', { name: 'Workspace' });
  const navigate = name => navbar().getByRole('link', { name, exact: true }).click();

  if (resume) {
    const { unsafe, protectedRun } = JSON.parse(await readFile(report, 'utf8'));
    for (const [path, expected] of [[unsafe, '2'], [protectedRun, '1']]) {
      await page.goto(base + path);
      await heading('Execution and verification').waitFor();
      assert.equal(await fact(page, 'Observed records').innerText(), expected);
      await page.getByText('Target returned record IDs', { exact: false }).waitFor();
    }
    await navigate('Experiment History');
    await button('Connected application').click();
    await page.getByRole('table').waitFor();
    assert.ok(await page.getByRole('row').count() >= 3);
    console.log('PASS restart: both SQL results and MongoDB traces remain in the original browser workspace.');
  } else {
    await page.goto(base);
    await page.getByRole('heading', { name: 'Find out what survives a retry.' }).waitFor();
    await link('Connect an application').click();
    await heading('Integration Hub').waitFor();
    await button('Connect sample application').click();
    await heading('Reference Orders').waitFor();
    await button('Test connection').click();
    await page.getByText('Connection verified').waitFor();
    await button('Edit Unsafe order demo').click();
    await page.getByLabel('Request JSON').fill('[]');
    await button('Save profile').click();
    await page.getByText('Enter one valid JSON object for the request body.').waitFor();
    await page.getByLabel('Request JSON').fill('{"sku":"ORBIT","quantity":2}');
    await button('Save profile').click();
    await page.getByText('Profile saved').waitFor();
    await button('Edit Protected order').click();
    await page.getByLabel('Request JSON').fill('{"sku":"ORBIT","quantity":2}');
    await button('Save profile').click();
    await page.getByText('Profile saved').waitFor();
    await heading('Saved test profiles').waitFor();
    await page.screenshot({ path: join(artifacts, 'integration.jpg'), type: 'jpeg', quality: 84 });
    const appPath = new URL(page.url()).pathname;
    const [unsafeProfile, protectedProfile] = await Promise.all([
      page.getByRole('option', { name: 'Unsafe order demo' }).getAttribute('value'),
      page.getByRole('option', { name: 'Protected order' }).getAttribute('value'),
    ]);
    await page.getByLabel('Test profile').selectOption(unsafeProfile);
    await button('Run connected test').click();
    await heading('Execution and verification').waitFor();
    assert.equal(await fact(page, 'Observed records').innerText(), '2');
    await page.getByText('Target returned record IDs', { exact: false }).waitFor();
    const unsafe = new URL(page.url()).pathname;
    await page.goto(base + appPath);
    await page.getByLabel('Test profile').selectOption(protectedProfile);
    await button('Run connected test').click();
    await heading('Execution and verification').waitFor();
    assert.equal(await fact(page, 'Observed records').innerText(), '1');
    await page.getByText('Target returned record IDs', { exact: false }).waitFor();
    const protectedRun = new URL(page.url()).pathname;
    await link('Open request timeline').click();
    await heading('Request Timeline').waitFor();
    await page.getByText('Retrying the same saved profile and logical request').waitFor();
    await link('Experiment details').click();
    await heading('Execution and verification').waitFor();
    await navigate('Experiment History');
    await button('Connected application').click();
    const filtered = page.waitForResponse(response =>
      new URL(response.url()).pathname === '/api/connected-runs' &&
      new URL(response.url()).searchParams.has('integration') && response.ok());
    await page.getByLabel('Application').selectOption({ label: 'Reference Orders' });
    assert.equal((await (await filtered).json()).length, 2);
    await page.getByRole('row').nth(2).waitFor();
    assert.equal(await page.getByRole('row').count(), 3);
    await navigate('Dashboard');
    await heading('Connected applications').waitFor();
    await fact(page, 'Connected runs').waitFor();
    assert.equal(await fact(page, 'Connected runs').innerText(), '2');
    assert.equal(await fact(page.locator('section').filter({ has: heading('Connected applications') }), 'Duplicates prevented').innerText(), '1');
    await navigate('Recovery Comparison');
    await button('Connected application').click();
    await button('Run connected comparison').click();
    const a = page.locator('.connected-comparison > section').filter({ has: heading('Unsafe order demo') });
    const b = page.locator('.connected-comparison > section').filter({ has: heading('Protected order') });
    await heading('Unsafe order demo').waitFor();
    await heading('Protected order').waitFor();
    assert.equal(await fact(a, 'Observed records').innerText(), '2');
    assert.equal(await fact(b, 'Observed records').innerText(), '1');
    await page.screenshot({ path: join(artifacts, 'comparison.jpg'), type: 'jpeg', quality: 84, fullPage: true });
    await button('Built-in demo').click();
    await button('Run comparison').click();
    await page.getByRole('link', { name: 'Inspect results' }).first().waitFor();
    await page.getByRole('link', { name: 'Inspect results' }).last().click();
    await heading('Committed orders').waitFor();
    await navigate('Sample Checkout');
    await page.getByLabel('Simulate a timeout after commit').check();
    await button('Place simulated order').click();
    await page.getByRole('alert').waitFor();
    await button('Retry same request').click();
    await page.getByText(/Recovered original order #/).waitFor();
    await navigate('Simulation Lab');
    await button('Run experiment').click();
    await link('Inspect results').waitFor();
    await navigate('Request Timeline');
    await page.getByRole('combobox', { name: 'Experiment' }).waitFor();
    await page.setViewportSize({ width: 390, height: 844 });
    await button('Open navigation').focus();
    await page.keyboard.press('Enter');
    await navbar().getByRole('link', { name: 'Dashboard', exact: true }).focus();
    await page.keyboard.press('Enter');
    await heading('Dashboard').waitFor();
    await fact(page, 'Connected runs').waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    await button('Open navigation').click();
    await button('Reset demo data').click();
    const dialog = page.getByRole('alertdialog');
    await dialog.waitFor();
    assert.equal(await page.evaluate(() => document.activeElement.textContent), 'Cancel');
    await page.keyboard.press('Escape');
    await dialog.waitFor({ state: 'hidden' });
    await context.storageState({ path: storage });
    await writeFile(report, JSON.stringify({ unsafe, protectedRun }));
    if (process.env.RETRIOVA_EXPECT_PUBLIC === 'true') {
      const [cookie] = (await context.cookies()).filter(item => item.name === '__Host-retriova');
      assert.ok(cookie?.httpOnly && cookie.secure && cookie.sameSite === 'Strict');
      const guest = await browser.newContext();
      try {
        const outsider = await guest.newPage();
        await outsider.goto(base + protectedRun);
        await outsider.getByRole('alert').getByText('Connected experiment not found').waitFor();
        const dashboard = await guest.request.get(base + '/api/dashboard');
        assert.equal((await dashboard.json()).total, 0);
        const targets = await guest.request.get(base + '/api/integration-targets');
        assert.deepEqual((await targets.json()).map(target => target.id), ['SAMPLE']);
      } finally {
        await guest.close();
      }
      console.log('PASS public mode: secure cookie, separate visitor history, and only the reference target allowed.');
    }
    console.log('PASS browser journey: all built-in screens, integration setup, validation, both reference modes, comparison, filters, evidence, mobile keyboard navigation and reset dialog.');
  }
  assert.deepEqual(clientErrors, []);
} finally {
  await browser.close();
}
