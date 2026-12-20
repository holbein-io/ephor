import { apiClient } from './client';
import { Remediation } from '../../types';

export const remediationService = {
  async getByVulnerability(vulnerabilityId: number): Promise<Remediation[]> {
    return apiClient.get(`/remediations/vulnerability/${vulnerabilityId}`);
  }
};
