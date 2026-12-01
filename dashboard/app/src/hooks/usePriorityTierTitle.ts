import { useQuery } from '@tanstack/react-query';
import { dashboardService } from '../services/api';
import { getPriorityTierColor } from '../constants/colors';

// Tier rules are server configuration (ADR-008) and only change on an API restart.
export function usePriorityTierTitle() {
  const { data: rules } = useQuery({
    queryKey: ['priority-rules'],
    queryFn: () => dashboardService.getPriorityRules(),
    staleTime: Infinity
  });

  return (tier: string) => {
    const title = getPriorityTierColor(tier)?.title ?? tier;
    const condition = rules?.find(rule => rule.tier === tier)?.condition;
    return condition ? `${title}: deployed AND ${condition}` : title;
  };
}
