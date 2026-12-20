import { apiClient } from './client';
import { SbomMetadata, SbomCoverage, PackageSearchResult, PageResponse, UnreportedCve, UnreportedCveSummary, UnreportedCveFilters } from '../../types';

export const sbomService = {
  async getMetadata(imageReference: string): Promise<SbomMetadata> {
    return apiClient.get('/sbom/metadata', { image_reference: imageReference });
  },

  async getCoverage(): Promise<SbomCoverage> {
    return apiClient.get('/sbom/coverage');
  },

  async checkAvailability(imageReferences: string[]): Promise<{ availability: Record<string, boolean> }> {
    return apiClient.post('/sbom/availability', { image_references: imageReferences });
  },

  getDownloadUrl(imageReference: string): string {
    return `/api/v1/sbom/download?image_reference=${encodeURIComponent(imageReference)}`;
  },

  async searchPackages(name: string, type?: string, page = 0, size = 25): Promise<PageResponse<PackageSearchResult>> {
    return apiClient.get('/sbom/packages/search', { name, type, page, size });
  },

  async getImagesByPackage(name: string, version?: string): Promise<string[]> {
    return apiClient.get('/sbom/packages/images', { name, version });
  },

  async getUnreportedCves(filters: UnreportedCveFilters = {}, page = 0, size = 25): Promise<PageResponse<UnreportedCve>> {
    return apiClient.get('/sbom/alerts/unreported', { ...filters, page, size });
  },

  async getUnreportedCveSummary(): Promise<UnreportedCveSummary> {
    return apiClient.get('/sbom/alerts/unreported/summary');
  },

};
