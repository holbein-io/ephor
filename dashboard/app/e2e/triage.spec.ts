import { expect, Page, test } from '@playwright/test';
import { ingest, newScan } from './scan';

function finding(page: Page, cve: string) {
  return page.locator('div.border.rounded-lg').filter({ has: page.getByRole('heading', { name: cve, exact: true }) });
}

test('a session goes from preparation to decisions, and the next scan verifies the fix', async ({ page, request }) => {
  const scan = newScan(2);
  const [fixed, notAffected] = scan.cves;
  await ingest(request, scan);

  await page.goto('/triage');
  const created = page.waitForResponse((r) => r.url().endsWith('/triage/sessions') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'New Session' }).click();
  expect((await (await created).json()).prep_lead).toBe('dev-user');

  const search = page.getByPlaceholder('Search by CVE ID, package name...');
  await search.fill(fixed);
  await finding(page, fixed).getByRole('button', { name: 'Notes' }).click();
  await page.getByPlaceholder('Add notes for the triage session...').fill('Patch is out');
  await page.getByRole('button', { name: 'Add with Notes' }).click();
  await expect(finding(page, fixed).getByRole('button', { name: 'Added' })).toBeDisabled();

  await search.fill(notAffected);
  await finding(page, notAffected).getByRole('button', { name: 'Add', exact: true }).click();
  await expect(finding(page, notAffected).getByRole('button', { name: 'Added' })).toBeDisabled();

  await page.getByRole('button', { name: 'Start Session' }).click();
  await expect(page.getByText('Triage Decision')).toBeVisible();
  for (let i = 0; i < 2; i++) {
    const current = await page.getByRole('heading', { name: /^CVE-2099-/ }).textContent();
    if (current?.trim() === fixed) {
      await expect(page.getByText('Patch is out')).toBeVisible();
      await page.getByRole('button', { name: 'Needs Remediation' }).click();
    } else {
      await page.getByRole('button', { name: 'False Positive' }).click();
    }
    await expect(page.getByRole('heading', { name: current!.trim() })).toBeHidden();
  }
  await expect(page.getByText('All Decisions Complete!')).toBeVisible();

  await page.getByRole('button', { name: 'Complete Session' }).click();
  await expect(page.getByText('Session Review Summary')).toBeVisible();
  await expect(page.getByRole('link', { name: notAffected })).toBeVisible();

  await page.getByRole('link', { name: fixed }).click();
  await expect(page.getByText('Open', { exact: true }).and(page.locator(':not(option)'))).toBeVisible();

  await ingest(request, { ...scan, cves: [notAffected] });
  await page.reload();
  await expect(page.getByText('Verified gone by scan')).toBeVisible();
});
