import { APIRequestContext, expect } from '@playwright/test';

export interface TestScan {
  namespace: string;
  cves: string[];
}

// Unique names keep the tests independent.
export function newScan(cveCount: number): TestScan {
  const id = Math.floor(Math.random() * 1e9);
  return {
    namespace: `e2e-${id}`,
    cves: Array.from({ length: cveCount }, (_, i) => `CVE-2099-${id}${i}`),
  };
}

export async function ingest(request: APIRequestContext, { namespace, cves }: TestScan) {
  const now = new Date().toISOString();
  const response = await request.post('/api/v1/scans/ingest', {
    data: {
      namespace,
      scan_label: 'e2e',
      status: 'completed',
      started_at: now,
      completed_at: now,
      workloads: [{
        namespace,
        name: 'web',
        kind: 'Deployment',
        containers: [{
          name: 'app',
          image_name: 'example/web',
          image_tag: '1.0',
          vulnerabilities: cves.map((cve_id) => ({
            cve_id,
            package_name: 'libexample',
            package_version: '1.0.0',
            fixed_version: '1.0.1',
            severity: 'HIGH',
            title: `Example flaw ${cve_id}`,
            scanner_type: 'trivy',
          })),
        }],
      }],
    },
  });
  expect(response.ok(), await response.text()).toBeTruthy();
}
