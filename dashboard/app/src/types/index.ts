export type SeverityLevel = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'UNKNOWN';
export type RemediationStatus = 'planned' | 'in_progress' | 'completed' | 'abandoned';
export type RemediationPriority = 'critical' | 'high' | 'medium' | 'low';
export type CompletionMethod = 'auto_resolved' | 'manual' | 'version_upgrade';
export type TriageStatus = 'accepted_risk' | 'false_positive' | 'needs_remediation';

export interface Vulnerability {
  id: number;
  cve_id: string;
  package_name: string;
  package_version?: string;
  severity: 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'UNKNOWN';
  title?: string;
  description?: string;
  primary_url?: string;
  published_date?: string;
  fixed_version?: string;
  scanner_type: string;
  package_class?: string;
  package_type?: string;
  references?: string[];
  cvss_v3_vector?: string;
  cvss_v3_score?: number;
  // KEV/EPSS exploitation enrichment (ADR-004); absent until the feeds have run.
  kev_listed?: boolean;
  kev_date_added?: string;
  epss_score?: number;
  epss_percentile?: number;
  // Derived priority tier "P0".."P3" (ADR-004 Phase 2); present on list rows.
  priority_tier?: string;
  first_detected: string;
  last_seen: string;
  affected_workloads?: number;
  image_names?: string;
  namespaces?: string;
  workloads?: Workload[];
  // Single status, or "mixed" when instances disagree; always computed over every workload.
  status?: string;
  // Workloads per status; a mixed workload counts under each of its statuses.
  status_counts?: Record<string, number>;
}

export interface Workload {
  id: number;
  scan_id: number;
  namespace: string;
  name: string;
  kind: 'Deployment' | 'StatefulSet' | 'DaemonSet' | 'Pod' | 'CronJob';
  image_names?: string;
  created_at: string;
  status?: string;
  labels?: Record<string, string>;
  containers?: WorkloadContainerStatus[];
}

export interface WorkloadContainerStatus {
  instance_id: number;
  name: string;
  image: string;
  status: string;
  policy?: { id: number; name: string } | null;
}

export type PolicyEffect = 'accepted_risk' | 'false_positive';

export interface PolicyMatch {
  cve_id?: string[] | null;
  package_name?: string[] | null;
  severity?: string[] | null;
  tier?: string[] | null;
  fix_available?: boolean | null;
  namespace?: string[] | null;
  workload_labels?: Record<string, string> | null;
  image?: string[] | null;
}

export interface PolicyWake {
  kev_listed: boolean;
  epss_at_least?: number | null;
  fix_available: boolean;
}

export interface PolicyRequest {
  name: string;
  reason: string;
  effect: PolicyEffect;
  enabled: boolean;
  match: PolicyMatch;
  wake: PolicyWake;
  expires_on?: string | null;
}

export interface Policy extends PolicyRequest {
  id: number;
  created_by?: string;
  created_at: string;
  updated_at: string;
  decided_instances: number;
}

export interface PolicyDecision {
  instance_id: number;
  vulnerability_id: number;
  cve_id: string;
  package_name: string;
  severity: string;
  namespace: string;
  workload: string;
  container: string;
}

export interface PolicyDetail {
  policy: Policy;
  decisions: PolicyDecision[];
}

export interface PolicyPreview {
  instances: number;
  vulnerabilities: number;
  workloads: number;
  held_back: number;
  held_back_tiers: string[];
}

export interface Comment {
  id: number;
  vulnerability_id: number;
  author: string;
  comment: string;
  comment_type: 'triage' | 'escalation' | 'resolution';
  created_at: string;
}

export interface Scan {
  id: number;
  namespace: string;
  scan_label: string;
  status: 'running' | 'completed' | 'failed';
  started_at: string;
  completed_at?: string;
  trivy_version?: string;
}

export interface PaginatedResponse<T> {
  data: T[];
  pagination: {
    page: number;
    limit: number;
    total: number;
    total_pages: number;
    has_next: boolean;
    has_prev: boolean;
  };
}

export interface DashboardMetrics {
  total_vulnerabilities: number;
  total_active_vulnerabilities: number;
  by_severity: {
    CRITICAL: number;
    HIGH: number;
    MEDIUM: number;
    LOW: number;
    UNKNOWN: number;
  };
  by_status: {
    open: number;
    resolved: number;
    false_positive: number;
    accepted_risk: number;
    triaged: number;
  };
  by_priority: {
    P0: number;
    P1: number;
    P2: number;
    P3: number;
  };
  action_now: number;
}

export interface VulnerabilityTrend {
  date: string;
  total: number;
  critical: number;
  high: number;
  medium: number;
  low: number;
}

export interface VulnerabilityFilters {
  severity?: string[];
  status?: string[];
  namespace?: string;
  scanner_type?: string;
  search?: string;
  workload?: number;
  first_detected_from?: string;
  first_detected_to?: string;
  last_seen_from?: string;
  last_seen_to?: string;
  page?: number;
  limit?: number;
  sort_by?: 'severity' | 'first_detected' | 'last_seen' | 'cve_id' | 'priority' | 'epss';
  sort_order?: 'asc' | 'desc';
  // Exploitation filters (ADR-004 Phase 2).
  kev_only?: boolean;
  deployed_only?: boolean;
  fixable_only?: boolean;
  min_epss?: number;
}

export interface TriageSession {
  id: number;
  session_date: string;
  status: 'PREPARING' | 'ACTIVE' | 'COMPLETED' | 'CANCELLED';
  attendees?: string[];
  notes?: string;
  prep_completed_at?: string;
  session_started_at?: string;
  prep_lead?: string;
  prep_notes?: string;
  preparations_count: number;
  decisions_count: number;
  session_duration_minutes?: number;
  prep_duration_minutes?: number;
  created_at: string;
  completed_at?: string;
  decisions?: TriageDecision[];
}

export interface TriageDecision {
  id: number;
  session_id: number;
  vulnerability_id: number;
  decision: 'accept_risk' | 'escalate' | 'remediate' | 'false_positive';
  assigned_to?: string;
  target_date?: string;
  notes?: string;
  created_at: string;
  cve_id?: string;
  package_name?: string;
  package_version?: string;
  severity?: string;
  title?: string;
  description?: string;
  primary_url?: string;
  fixed_version?: string;
  affected_instances?: number;
  affected_workloads?: number;
  remediation_id?: number;
  remediation_status?: 'planned' | 'in_progress' | 'completed' | 'abandoned';
  remediation_priority?: 'critical' | 'high' | 'medium' | 'low';
  remediation_completed_at?: string;
  remediation_completion_method?: 'auto_resolved' | 'manual' | 'version_upgrade';
  remediation_updated_at?: string;
  workloads?: Workload[];
}

export interface TriagePreparation {
  id?: number;
  session_id: number;
  vulnerability_id: number;
  prep_status: 'pending' | 'reviewed' | 'flagged' | 'needs_discussion';
  prep_notes?: string;
  priority_flag: 'low' | 'medium' | 'high' | 'critical';
  prep_by: string;
  prep_at: string;
  cve_id?: string;
  package_name?: string;
  package_version?: string;
  severity?: string;
  title?: string;
  description?: string;
  primary_url?: string;
  fixed_version?: string;
  affected_workloads?: AffectedWorkload[];
}

export interface Remediation {
  id?: number;
  vulnerability_id: number;
  triage_decision_id?: number;
  assigned_to?: string;
  target_date?: string;
  priority?: RemediationPriority;
  status: RemediationStatus;
  completed_at?: string;
  completion_method?: CompletionMethod;
  completed_by?: string;
  notes?: string;
  created_at?: string;
  updated_at?: string;
  comments?: RemediationComment[];
}

export interface RemediationComment {
  id?: number;
  remediation_id: number;
  author: string;
  comment: string;
  created_at: string;
}

export interface RemediationWithDetails extends Remediation {
  vulnerability?: Vulnerability;
  triage_decision?: TriageDecision;
  triage_session?: TriageSession;
}

export interface AffectedWorkload {
  id: number;
  name: string;
  namespace: string;
  kind: string;
  image_names?: string;
  instance_id?: number;
  instance_status?: string;
  labels?: Record<string, string>;
}

export interface TriageSessionMetrics {
  session_id: number;
  total_vulnerabilities: number;
  decisions_made: number;
  bulk_operations_count: number;
  individual_decisions_count: number;
  prep_duration_minutes?: number;
  session_duration_minutes?: number;
  efficiency_score?: number;
  prep_completion_rate?: number;
  decision_breakdown?: {
    accept_risk?: number;
    escalate?: number;
    remediate?: number;
    false_positive?: number;
  };
  calculated_at: string;
}

export interface SbomMetadata {
  id: string;
  image_reference: string;
  format: string;
  first_seen: string;
  last_seen: string;
  package_count: number;
}

export interface SbomCoverage {
  total_images: number;
  images_with_sbom: number;
  format_breakdown: Record<string, number>;
}

export interface PackageSearchResult {
  name: string;
  version: string;
  type: string;
  purl: string;
  license: string;
  image_reference: string;
}

export interface PageResponse<T> {
  content: T[];
  total_elements: number;
  total_pages: number;
  number: number;
  size: number;
}

export interface UnreportedCve {
  cve_id: string;
  image_reference: string;
  vulnerability_id: number;
  severity: string;
  kev_listed: boolean;
  epss_score: number | null;
  published_date: string | null;
  title: string | null;
  fixed_versions: string[];
  packages: string[];
  namespaces: string[];
  workloads: string[];
}

export interface UnreportedCveSummary {
  total: number;
  kev_listed: number;
  epss_high: number;
  images: number;
}

export interface UnreportedCveFilters {
  namespace?: string;
  kev_only?: boolean;
  min_epss?: number;
  severity?: string;
}

export interface NamespaceComparison {
  namespace: string;
  critical: number;
  high: number;
  medium: number;
  low: number;
}

export interface PriorityRule {
  tier: string;
  condition: string;
}

export interface NamespacePriority {
  namespace: string;
  p0: number;
  p1: number;
  p2: number;
  p3: number;
}
