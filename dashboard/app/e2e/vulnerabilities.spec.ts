import { expect, test } from '@playwright/test';
import { ingest, newScan } from './scan';

test('a finding can be found, commented on and resolved', async ({ page, request }) => {
  const scan = newScan(1);
  const [cve] = scan.cves;
  await ingest(request, scan);

  await page.goto('/');
  await page.getByRole('link', { name: 'Vulnerabilities' }).first().click();
  await page.getByPlaceholder('Search CVE, package, or title...').fill(cve);
  await page.getByRole('link', { name: cve, exact: true }).click();
  await expect(page.getByRole('heading', { name: cve, exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Comment', exact: true }).click();
  await page.getByPlaceholder(/^Enter your comment/).fill('Checked with the team');
  await page.getByRole('button', { name: 'Add Comment' }).click();
  await expect(page.getByText('Checked with the team')).toBeVisible();

  page.once('dialog', (dialog) => dialog.accept());
  await page.getByTitle('Delete comment').click();
  await expect(page.getByText('No comments yet')).toBeVisible();

  await page.getByRole('button', { name: 'Resolve' }).click();
  await expect(page.getByRole('button', { name: 'Reopen' })).toBeVisible();
});
