import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { exportsService } from '../services/api';
import { useUser } from '../contexts/UserContext';
import { ExportRecordType } from '../types';

/** The Jira issues a record was exported to. Renders nothing when there is no export. */
export function ExportBadges({ recordType, recordId }: { recordType: ExportRecordType; recordId: number }) {
  const { hasPermission } = useUser();
  const queryClient = useQueryClient();
  const queryKey = ['exports', recordType, recordId];
  const { data: exports } = useQuery({ queryKey, queryFn: () => exportsService.of(recordType, recordId) });
  const retry = useMutation({
    mutationFn: exportsService.retry,
    onSuccess: () => queryClient.invalidateQueries({ queryKey })
  });

  if (!exports?.length) return null;

  return (
    <ul className="space-y-1 text-xs">
      {exports.map((item) => (
        <li key={item.id}>
          <span className="text-text-tertiary">Jira {item.target}: </span>
          {item.issue_key && (item.issue_url ? (
            <a href={item.issue_url} target="_blank" rel="noreferrer" className="font-mono text-accent hover:underline">
              {item.issue_key}
            </a>
          ) : (
            <span className="font-mono text-text-primary">{item.issue_key}</span>
          ))}
          {item.state === 'pending' && <span className="text-text-tertiary"> export pending</span>}
          {item.state === 'failed' && (
            <>
              <span className="text-danger"> export failed</span>
              {hasPermission('MANAGE_ADMIN') && (
                <button
                  type="button"
                  className="ml-2 text-accent hover:underline disabled:opacity-50"
                  disabled={retry.isPending}
                  onClick={() => retry.mutate(item.id)}
                >
                  Retry
                </button>
              )}
              {item.last_error && <p className="text-text-tertiary break-words">{item.last_error}</p>}
            </>
          )}
        </li>
      ))}
    </ul>
  );
}
