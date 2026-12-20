import { Fragment, useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ChevronDown, ChevronRight, Plus, ShieldCheck, Trash2 } from 'lucide-react';
import { policiesService } from '../services/api';
import { useUser } from '../contexts/UserContext';
import { Policy, PolicyRequest } from '../types';
import { cn, formatDateOnly, pluralize } from '../utils';
import { StatusBadge } from '../components/StatusBadge';
import { SeverityBadge } from '../components/SeverityBadge';
import { PolicyForm } from '../components/policies/PolicyForm';
import { ExportBadges } from '../components/ExportBadges';
import {
  Button,
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '../components/ui';

const headerClass = 'px-5 py-3 text-left text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary';

function matchSummary(policy: Policy): string[] {
  const { match } = policy;
  const parts: string[] = [];
  if (match.cve_id?.length) parts.push(match.cve_id.join(', '));
  if (match.package_name?.length) parts.push(`package ${match.package_name.join(', ')}`);
  if (match.severity?.length) parts.push(`severity ${match.severity.join(', ')}`);
  if (match.tier?.length) parts.push(`tier ${match.tier.join(', ')}`);
  if (match.fix_available != null) parts.push(match.fix_available ? 'fix available' : 'no fix');
  if (match.namespace?.length) parts.push(`namespace ${match.namespace.join(', ')}`);
  if (match.workload_labels) {
    parts.push(`labels ${Object.entries(match.workload_labels).map(([k, v]) => `${k}=${v}`).join(', ')}`);
  }
  if (match.image?.length) parts.push(`image ${match.image.join(', ')}`);
  return parts;
}

function wakeSummary(policy: Policy): string[] {
  const parts: string[] = [];
  if (policy.wake.kev_listed) parts.push('KEV-listed');
  if (policy.wake.epss_at_least != null) parts.push(`EPSS ≥ ${(policy.wake.epss_at_least * 100).toFixed(0)}%`);
  if (policy.wake.fix_available) parts.push('fix available');
  if (policy.expires_on) parts.push(`after ${formatDateOnly(policy.expires_on)}`);
  return parts;
}

export function Policies() {
  const { hasPermission } = useUser();
  const canManage = hasPermission('MANAGE_POLICIES');
  const queryClient = useQueryClient();
  const [formOpen, setFormOpen] = useState(false);
  const [expanded, setExpanded] = useState<number | null>(null);
  const [toDelete, setToDelete] = useState<Policy | null>(null);

  const { data: policies, isLoading } = useQuery({ queryKey: ['policies'], queryFn: policiesService.list });

  // A policy change moves findings between statuses, so every finding query is stale.
  const refresh = () => queryClient.invalidateQueries();

  const toggleMutation = useMutation({
    mutationFn: (policy: Policy) => {
      const { name, reason, effect, match, wake, expires_on } = policy;
      const request: PolicyRequest = { name, reason, effect, match, wake, expires_on, enabled: !policy.enabled };
      return policiesService.update(policy.id, request);
    },
    onSuccess: refresh,
  });
  const deleteMutation = useMutation({
    mutationFn: (policy: Policy) => policiesService.delete(policy.id),
    onSuccess: () => {
      setToDelete(null);
      refresh();
    },
  });

  return (
    <div className="space-y-3">
      <div className="flex items-start justify-between animate-fade-up">
        <div>
          <h1 className="font-display text-2xl italic text-text-primary tracking-tight">Policies</h1>
          <p className="text-sm text-text-tertiary mt-1 max-w-2xl">
            A policy is a standing decision. It decides every open finding it matches, now and later,
            and the finding returns to open when the policy stops applying.
          </p>
        </div>
        {canManage && (
          <Button onClick={() => setFormOpen(true)}>
            <Plus />
            New policy
          </Button>
        )}
      </div>

      <div className="bg-bg-secondary border border-border rounded-2xl overflow-hidden animate-fade-up delay-1">
        {isLoading ? (
          <div className="px-6 py-12 text-center">
            <div className="inline-block h-5 w-5 border-2 border-accent border-t-transparent rounded-full animate-spin" />
          </div>
        ) : !policies?.length ? (
          <div className="px-6 py-12 text-center">
            <ShieldCheck className="h-8 w-8 text-text-tertiary mx-auto mb-3" />
            <p className="text-sm text-text-tertiary">No policies yet. Every finding is decided individually.</p>
          </div>
        ) : (
          <table className="w-full">
            <thead>
              <tr className="border-b border-border">
                <th className={headerClass}>Policy</th>
                <th className={headerClass}>Decides</th>
                <th className={headerClass}>Matches</th>
                <th className={headerClass}>Returns when</th>
                <th className={cn(headerClass, 'text-right')}>Instances</th>
                {canManage && <th className={headerClass} />}
              </tr>
            </thead>
            <tbody>
              {policies.map((policy) => {
                const isOpen = expanded === policy.id;
                const wake = wakeSummary(policy);
                return (
                  <Fragment key={policy.id}>
                    <tr className={cn('border-b border-border/50 align-top', !policy.enabled && 'opacity-60')}>
                      <td className="px-5 py-3.5">
                        <button
                          type="button"
                          onClick={() => setExpanded(isOpen ? null : policy.id)}
                          aria-expanded={isOpen}
                          className="flex items-center gap-1.5 text-sm font-medium text-text-primary hover:text-accent text-left"
                        >
                          {isOpen ? <ChevronDown className="h-3.5 w-3.5" /> : <ChevronRight className="h-3.5 w-3.5" />}
                          {policy.name}
                        </button>
                        <p className="text-caption text-text-tertiary mt-0.5 ml-5 max-w-[320px]">{policy.reason}</p>
                        <p className="text-caption text-text-tertiary mt-0.5 ml-5">
                          {policy.created_by} • {formatDateOnly(policy.created_at)}
                        </p>
                      </td>
                      <td className="px-5 py-3.5">
                        <StatusBadge status={policy.effect} />
                      </td>
                      <td className="px-5 py-3.5">
                        <div className="flex flex-col gap-0.5">
                          {matchSummary(policy).map((part) => (
                            <span key={part} className="font-mono text-xs text-text-secondary">{part}</span>
                          ))}
                        </div>
                      </td>
                      <td className="px-5 py-3.5">
                        <span className="text-xs text-text-secondary">{wake.length ? wake.join(', ') : '-'}</span>
                      </td>
                      <td className="px-5 py-3.5 text-right font-mono text-sm text-text-primary">
                        {policy.decided_instances.toLocaleString()}
                      </td>
                      {canManage && (
                        <td className="px-5 py-3.5">
                          <div className="flex items-center justify-end gap-2">
                            <Button
                              variant="outline"
                              size="sm"
                              disabled={toggleMutation.isPending}
                              onClick={() => toggleMutation.mutate(policy)}
                            >
                              {policy.enabled ? 'Disable' : 'Enable'}
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              aria-label={`Delete policy ${policy.name}`}
                              onClick={() => setToDelete(policy)}
                            >
                              <Trash2 />
                            </Button>
                          </div>
                        </td>
                      )}
                    </tr>
                    {isOpen && (
                      <tr className="border-b border-border/50 bg-bg-primary/40">
                        <td colSpan={canManage ? 6 : 5} className="px-5 py-3">
                          <ExportBadges recordType="POLICIES" recordId={policy.id} />
                          <PolicyDecisions policyId={policy.id} />
                        </td>
                      </tr>
                    )}
                  </Fragment>
                );
              })}
            </tbody>
          </table>
        )}
      </div>

      {formOpen && (
        <PolicyForm
          onClose={() => setFormOpen(false)}
          onSaved={() => {
            setFormOpen(false);
            refresh();
          }}
        />
      )}

      <Dialog open={!!toDelete} onOpenChange={(open) => { if (!open) setToDelete(null); }}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>Delete policy?</DialogTitle>
            <DialogDescription>
              {toDelete && (
                <>
                  <span className="text-text-primary font-medium">{toDelete.name}</span> currently decides{' '}
                  <span className="font-mono">{pluralize(toDelete.decided_instances, 'instance')}</span>. They return
                  to open, unless another policy matches them.
                </>
              )}
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setToDelete(null)}>Cancel</Button>
            <Button
              variant="destructive"
              disabled={deleteMutation.isPending}
              onClick={() => toDelete && deleteMutation.mutate(toDelete)}
            >
              Delete
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}

function PolicyDecisions({ policyId }: { policyId: number }) {
  const { data, isLoading } = useQuery({
    queryKey: ['policy', policyId],
    queryFn: () => policiesService.get(policyId),
  });

  if (isLoading) return <p className="text-sm text-text-tertiary">Loading…</p>;
  if (!data?.decisions.length) {
    return <p className="text-sm text-text-tertiary">This policy decides no finding at the moment.</p>;
  }

  return (
    <ul className="space-y-1">
      {data.decisions.map((decision) => (
        <li key={decision.instance_id} className="flex items-center gap-3 text-sm">
          <SeverityBadge severity={decision.severity} />
          <Link
            to={`/vulnerabilities/${decision.vulnerability_id}`}
            className="font-mono font-medium text-text-primary hover:text-accent"
          >
            {decision.cve_id}
          </Link>
          <span className="font-mono text-xs text-text-secondary">{decision.package_name}</span>
          <span className="text-xs text-text-tertiary">
            {decision.namespace} / {decision.workload} / {decision.container}
          </span>
        </li>
      ))}
      {data.decisions.length < data.policy.decided_instances && (
        <li className="text-caption text-text-tertiary">
          Showing {data.decisions.length} of {data.policy.decided_instances.toLocaleString()}.
        </li>
      )}
    </ul>
  );
}
