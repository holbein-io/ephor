import { expect, Page, test } from '@playwright/test';
import { ingest, newScan } from './scan';

async function expectStatus(page: Page, cve: string, status: string) {
  await page.goto(`/vulnerabilities?search=${cve}&status=open,accepted_risk`);
  await expect(page.getByRole('row').filter({ hasText: cve })).toContainText(status);
}

test('a policy decides matching findings until it is deleted', async ({ page, request }) => {
  const scan = newScan(1);
  const [cve] = scan.cves;
  const name = `Accept ${cve}`;
  await ingest(request, scan);
  await expectStatus(page, cve, 'Open');

  await page.goto('/policies');
  await page.getByRole('button', { name: 'New policy' }).click();
  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('Reason').fill('Not reachable');
  await page.getByLabel('CVE IDs').fill(cve);
  await page.getByRole('button', { name: 'Preview' }).click();
  await expect(page.getByRole('status')).toContainText('Decides 1 open instance of 1 vulnerability');
  await page.getByRole('button', { name: 'Save policy' }).click();
  await expect(page.getByRole('row').filter({ hasText: name })).toBeVisible();
  await expectStatus(page, cve, 'Accepted Risk');

  await page.goto('/policies');
  await page.getByRole('button', { name: `Delete policy ${name}` }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByRole('row').filter({ hasText: name })).toBeHidden();
  await expectStatus(page, cve, 'Open');
});
