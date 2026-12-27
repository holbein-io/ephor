const SEVERITY_COLORS = {
  CRITICAL: {
    tailwind: 'text-severity-critical bg-severity-critical/15 border-severity-critical/30'
  },
  HIGH: {
    tailwind: 'text-severity-high bg-severity-high/15 border-severity-high/30'
  },
  MEDIUM: {
    tailwind: 'text-severity-medium bg-severity-medium/15 border-severity-medium/30'
  },
  LOW: {
    tailwind: 'text-severity-low bg-severity-low/15 border-severity-low/30'
  },
  UNKNOWN: {
    tailwind: 'text-severity-unknown bg-severity-unknown/15 border-severity-unknown/30'
  }
} as const;

const PRIORITY_TIER_COLORS = {
  P0: {
    tailwind: 'text-severity-critical bg-severity-critical/10 border-severity-critical/30',
    label: 'P0',
    title: 'P0 - Act now'
  },
  P1: {
    tailwind: 'text-severity-high bg-severity-high/10 border-severity-high/30',
    label: 'P1',
    title: 'P1 - Urgent'
  },
  P2: {
    tailwind: 'text-severity-medium bg-severity-medium/10 border-severity-medium/30',
    label: 'P2',
    title: 'P2 - Plan'
  },
  P3: {
    tailwind: 'text-text-secondary bg-bg-tertiary border-border',
    label: 'P3',
    title: 'P3 - Monitor'
  }
} as const;

export function getPriorityTierColor(tier?: string): typeof PRIORITY_TIER_COLORS[keyof typeof PRIORITY_TIER_COLORS] | null {
  if (!tier) return null;
  return PRIORITY_TIER_COLORS[tier as keyof typeof PRIORITY_TIER_COLORS] || null;
}

export function getSeverityColor(severity: string): typeof SEVERITY_COLORS[keyof typeof SEVERITY_COLORS] {
  return SEVERITY_COLORS[severity as keyof typeof SEVERITY_COLORS] || SEVERITY_COLORS.UNKNOWN;
}
