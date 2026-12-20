import { apiClient } from './client';
import { Policy, PolicyDetail, PolicyPreview, PolicyRequest } from '../../types';

export const policiesService = {
  async list(): Promise<Policy[]> {
    return apiClient.get('/policies');
  },

  async get(id: number): Promise<PolicyDetail> {
    return apiClient.get(`/policies/${id}`);
  },

  async preview(policy: PolicyRequest): Promise<PolicyPreview> {
    return apiClient.post('/policies/preview', policy);
  },

  async create(policy: PolicyRequest): Promise<Policy> {
    return apiClient.post('/policies', policy);
  },

  async update(id: number, policy: PolicyRequest): Promise<Policy> {
    return apiClient.put(`/policies/${id}`, policy);
  },

  async delete(id: number): Promise<void> {
    return apiClient.delete(`/policies/${id}`);
  },
};
