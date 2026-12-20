import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ExportBadges } from './ExportBadges';
import { exportsService } from '../services/api';

vi.mock('../services/api', () => ({
  exportsService: { of: vi.fn(), retry: vi.fn() },
}));
vi.mock('../contexts/UserContext', () => ({
  useUser: () => ({ hasPermission: () => true }),
}));

describe('ExportBadges', () => {
  it('links the issue and offers a retry for a failed export', async () => {
    vi.mocked(exportsService.of).mockResolvedValue([
      { id: 1, target: 'itsec', record_type: 'POLICIES', record_id: 7, issue_key: 'SEC-1',
        issue_url: 'https://jira.example.com/browse/SEC-1', state: 'exported', updated_at: '' },
      { id: 2, target: 'ops', record_type: 'POLICIES', record_id: 7, state: 'failed',
        last_error: 'Jira answered 400', updated_at: '' },
    ]);
    vi.mocked(exportsService.retry).mockResolvedValue({ queued: 1 });

    render(
      <QueryClientProvider client={new QueryClient()}>
        <ExportBadges recordType="POLICIES" recordId={7} />
      </QueryClientProvider>
    );

    expect(await screen.findByRole('link', { name: 'SEC-1' })).toHaveAttribute('href', 'https://jira.example.com/browse/SEC-1');
    expect(screen.getByText('Jira answered 400')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    await waitFor(() => expect(vi.mocked(exportsService.retry).mock.calls[0][0]).toBe(2));
  });
});
