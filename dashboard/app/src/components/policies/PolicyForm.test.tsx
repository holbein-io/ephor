import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { PolicyForm } from './PolicyForm';
import { policiesService } from '../../services/api';

vi.mock('../../services/api', () => ({
  policiesService: { preview: vi.fn(), create: vi.fn() },
}));

describe('PolicyForm', () => {
  beforeEach(() => {
    vi.mocked(policiesService.preview).mockResolvedValue({ instances: 3, vulnerabilities: 1, workloads: 2, held_back: 0, held_back_tiers: ['P0', 'P1'] });
    vi.mocked(policiesService.create).mockResolvedValue({} as never);
  });

  it('saves only what was previewed', async () => {
    const onSaved = vi.fn();
    render(
      <QueryClientProvider client={new QueryClient()}>
        <PolicyForm onClose={vi.fn()} onSaved={onSaved} />
      </QueryClientProvider>
    );
    const preview = () => screen.getByRole('button', { name: 'Preview' });

    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Not reachable' } });
    fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Package is not loaded' } });
    expect(preview()).toBeDisabled();

    fireEvent.change(screen.getByLabelText('CVE IDs'), { target: { value: 'CVE-2025-0001, CVE-2025-0002' } });
    fireEvent.click(preview());
    expect(await screen.findByRole('status')).toHaveTextContent('Decides 3 open instances of 1 vulnerability in 2 workloads');

    fireEvent.change(screen.getByLabelText('Namespaces'), { target: { value: 'shop' } });
    expect(screen.queryByRole('button', { name: 'Save policy' })).toBeNull();

    fireEvent.click(preview());
    fireEvent.click(await screen.findByRole('button', { name: 'Save policy' }));

    await waitFor(() => expect(onSaved).toHaveBeenCalled());
    expect(vi.mocked(policiesService.create).mock.calls[0][0]).toMatchObject({
      effect: 'accepted_risk',
      match: { cve_id: ['CVE-2025-0001', 'CVE-2025-0002'], namespace: ['shop'], severity: null },
      wake: { kev_listed: false, epss_at_least: null, fix_available: false },
    });
  });
});
