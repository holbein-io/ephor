import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { policiesService } from '../../services/api';
import { PolicyEffect, PolicyPreview, PolicyRequest } from '../../types';
import { cn, pluralize } from '../../utils';
import {
  Button,
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  Label,
  Textarea,
} from '../ui';
import { FormField } from '../ui/form-field';
import { NativeSelect } from '../ui/native-select';

const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'UNKNOWN'];
const TIERS = ['P0', 'P1', 'P2', 'P3'];

interface PolicyFormProps {
  onClose: () => void;
  onSaved: () => void;
}

interface FormState {
  name: string;
  reason: string;
  effect: PolicyEffect;
  cveIds: string;
  packageNames: string;
  severities: string[];
  tiers: string[];
  fixAvailable: '' | 'true' | 'false';
  namespaces: string;
  labels: string;
  images: string;
  wakeKev: boolean;
  wakeFix: boolean;
  wakeEpss: string;
  expiresOn: string;
}

const emptyForm: FormState = {
  name: '', reason: '', effect: 'accepted_risk', cveIds: '', packageNames: '', severities: [], tiers: [],
  fixAvailable: '', namespaces: '', labels: '', images: '', wakeKev: false, wakeFix: false, wakeEpss: '',
  expiresOn: '',
};

function list(value: string): string[] | null {
  const items = value.split(/[\s,]+/).filter(Boolean);
  return items.length ? items : null;
}

function labels(value: string): Record<string, string> | null {
  const pairs = (list(value) ?? []).map((pair) => pair.split('=')).filter(([key, v]) => key && v);
  return pairs.length ? Object.fromEntries(pairs) : null;
}

function toRequest(form: FormState): PolicyRequest {
  return {
    name: form.name.trim(),
    reason: form.reason.trim(),
    effect: form.effect,
    enabled: true,
    match: {
      cve_id: list(form.cveIds),
      package_name: list(form.packageNames),
      severity: form.severities.length ? form.severities : null,
      tier: form.tiers.length ? form.tiers : null,
      fix_available: form.fixAvailable === '' ? null : form.fixAvailable === 'true',
      namespace: list(form.namespaces),
      workload_labels: labels(form.labels),
      image: list(form.images),
    },
    wake: {
      kev_listed: form.wakeKev,
      epss_at_least: form.wakeEpss === '' ? null : Number(form.wakeEpss) / 100,
      fix_available: form.wakeFix,
    },
    expires_on: form.expiresOn || null,
  };
}

function errorDetail(error: unknown): string {
  const data = (error as { response?: { data?: { detail?: string } } })?.response?.data;
  return data?.detail || (error as Error)?.message || 'The request failed.';
}

export function PolicyForm({ onClose, onSaved }: PolicyFormProps) {
  const [form, setForm] = useState<FormState>(emptyForm);
  const [preview, setPreview] = useState<PolicyPreview | null>(null);

  const previewMutation = useMutation({
    mutationFn: () => policiesService.preview(toRequest(form)),
    onSuccess: setPreview,
  });
  const saveMutation = useMutation({
    mutationFn: () => policiesService.create(toRequest(form)),
    onSuccess: onSaved,
  });

  // The preview belongs to the values it was computed for.
  const change = (next: (prev: FormState) => FormState) => {
    setForm(next);
    setPreview(null);
    previewMutation.reset();
  };
  const update = (changes: Partial<FormState>) => change((prev) => ({ ...prev, ...changes }));
  const toggle = (key: 'severities' | 'tiers', value: string) =>
    change((prev) => ({
      ...prev,
      [key]: prev[key].includes(value) ? prev[key].filter((v) => v !== value) : [...prev[key], value],
    }));

  const request = toRequest(form);
  const hasCriterion = Object.values(request.match).some((value) => value != null);
  const complete = request.name !== '' && request.reason !== '' && hasCriterion;
  const error = previewMutation.error || saveMutation.error;

  const chips = (key: 'severities' | 'tiers', values: string[]) => (
    <div className="flex flex-wrap gap-1.5">
      {values.map((value) => (
        <button
          key={value}
          type="button"
          aria-pressed={form[key].includes(value)}
          onClick={() => toggle(key, value)}
          className={cn(
            'h-8 px-3 rounded-md text-xs font-medium border transition-colors',
            form[key].includes(value)
              ? 'text-accent bg-accent-dim border-accent/40'
              : 'text-text-secondary bg-bg-secondary border-border hover:border-accent'
          )}
        >
          {value}
        </button>
      ))}
    </div>
  );

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>New policy</DialogTitle>
          <DialogDescription>
            All criteria you set must hold. Values are exact; separate several with commas.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <FormField label="Name" value={form.name} onChange={(e) => update({ name: e.target.value })} />
          <div className="space-y-1.5">
            <Label htmlFor="policy-reason">Reason</Label>
            <Textarea
              id="policy-reason"
              value={form.reason}
              placeholder="Why these findings are accepted or not affected"
              onChange={(e) => update({ reason: e.target.value })}
            />
          </div>
          <NativeSelect
            label="Decision"
            value={form.effect}
            onChange={(e) => update({ effect: e.target.value as PolicyEffect })}
            options={[
              { value: 'accepted_risk', label: 'Accepted risk' },
              { value: 'false_positive', label: 'False positive (not affected)' },
            ]}
          />

          <fieldset className="space-y-3 border-t border-border pt-4">
            <legend className="text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">Matches</legend>
            <FormField
              label="CVE IDs"
              value={form.cveIds}
              placeholder="CVE-2024-1234, CVE-2024-5678"
              onChange={(e) => update({ cveIds: e.target.value })}
            />
            <p className="text-caption text-text-tertiary">
              Without a CVE ID, a policy never covers the highest priority tiers.
            </p>
            <FormField label="Packages" value={form.packageNames} onChange={(e) => update({ packageNames: e.target.value })} />
            <div className="space-y-1.5">
              <Label>Severity</Label>
              {chips('severities', SEVERITIES)}
            </div>
            <div className="space-y-1.5">
              <Label>Priority tier</Label>
              {chips('tiers', TIERS)}
            </div>
            <NativeSelect
              label="Fix"
              value={form.fixAvailable}
              onChange={(e) => update({ fixAvailable: e.target.value as FormState['fixAvailable'] })}
              options={[
                { value: '', label: 'Any' },
                { value: 'false', label: 'No fix available' },
                { value: 'true', label: 'Fix available' },
              ]}
            />
            <FormField label="Namespaces" value={form.namespaces} onChange={(e) => update({ namespaces: e.target.value })} />
            <FormField
              label="Workload labels"
              value={form.labels}
              placeholder="team=web, tier=internal"
              onChange={(e) => update({ labels: e.target.value })}
            />
            <FormField
              label="Images"
              value={form.images}
              placeholder="registry.example.com/team/app"
              onChange={(e) => update({ images: e.target.value })}
            />
          </fieldset>

          <fieldset className="space-y-3 border-t border-border pt-4">
            <legend className="text-caption font-bold tracking-[0.1em] uppercase text-text-tertiary">
              Returns to open when
            </legend>
            <label className="flex items-center gap-2 text-sm text-text-primary">
              <input type="checkbox" checked={form.wakeKev} onChange={(e) => update({ wakeKev: e.target.checked })} />
              The CVE is listed in CISA KEV
            </label>
            <label className="flex items-center gap-2 text-sm text-text-primary">
              <input type="checkbox" checked={form.wakeFix} onChange={(e) => update({ wakeFix: e.target.checked })} />
              A fix becomes available
            </label>
            <FormField
              label="EPSS reaches (%)"
              type="number"
              min={0}
              max={100}
              value={form.wakeEpss}
              onChange={(e) => update({ wakeEpss: e.target.value })}
            />
            <FormField
              label="Expires after"
              type="date"
              value={form.expiresOn}
              onChange={(e) => update({ expiresOn: e.target.value })}
            />
          </fieldset>

          {preview && (
            <p role="status" className="text-sm text-text-primary bg-bg-tertiary border border-border rounded-lg px-3 py-2">
              Decides {pluralize(preview.instances, 'open instance')} of{' '}
              {pluralize(preview.vulnerabilities, 'vulnerability', 'vulnerabilities')} in{' '}
              {pluralize(preview.workloads, 'workload')} now, and every later match.
              {preview.held_back > 0 && (
                <span className="block text-warning mt-1">
                  {pluralize(preview.held_back, 'more instance')} {preview.held_back === 1 ? 'matches' : 'match'} but
                  {' '}stay open: they are {preview.held_back_tiers.join(' or ')} and their CVE is not named.
                </span>
              )}
            </p>
          )}
          {error && <p role="alert" className="text-sm text-danger">{errorDetail(error)}</p>}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Cancel</Button>
          {preview ? (
            <Button disabled={saveMutation.isPending} onClick={() => saveMutation.mutate()}>Save policy</Button>
          ) : (
            <Button disabled={!complete || previewMutation.isPending} onClick={() => previewMutation.mutate()}>
              Preview
            </Button>
          )}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
