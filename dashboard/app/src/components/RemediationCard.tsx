import { useQuery } from '@tanstack/react-query';
import { ClipboardList } from 'lucide-react';
import { Card, CardContent, CardHeader, CardTitle } from './ui/card';
import { Badge } from './ui/badge';
import { ExportBadges } from './ExportBadges';
import { remediationService } from '../services/api';
import { Remediation, RemediationStatus } from '../types';
import { formatDate } from '../utils';

const STATUS: Record<RemediationStatus, { label: string; variant: 'info' | 'success' | 'default' }> = {
  open: { label: 'Open', variant: 'info' },
  verified: { label: 'Verified gone by scan', variant: 'success' },
  closed: { label: 'Closed by a later decision', variant: 'default' }
};

export function RemediationCard({ vulnerabilityId }: { vulnerabilityId: number }) {
  const { data: remediations, isLoading } = useQuery({
    queryKey: ['vulnerability-remediations', vulnerabilityId],
    queryFn: () => remediationService.getByVulnerability(vulnerabilityId)
  });

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center space-x-2">
          <ClipboardList className="h-5 w-5" />
          <span>Remediation</span>
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        {isLoading ? (
          <div className="h-16 bg-bg-tertiary rounded animate-pulse"></div>
        ) : remediations?.length ? (
          remediations.map((remediation: Remediation) => (
            <div key={remediation.id} className="p-3 bg-bg-secondary rounded-lg border border-border space-y-1">
              <div className="flex items-center justify-between gap-2">
                <Badge variant={STATUS[remediation.status].variant} className="text-xs">
                  {STATUS[remediation.status].label}
                </Badge>
                <span className="text-xs text-text-tertiary">
                  {formatDate(remediation.created_at)}
                  {remediation.closed_at && ` to ${formatDate(remediation.closed_at)}`}
                </span>
              </div>
              {remediation.notes && <p className="text-sm text-text-secondary">{remediation.notes}</p>}
              <ExportBadges recordType="REMEDIATIONS" recordId={remediation.id} />
            </div>
          ))
        ) : (
          <p className="text-sm text-text-tertiary">
            None. A triage decision "needs remediation" creates one.
          </p>
        )}
      </CardContent>
    </Card>
  );
}
