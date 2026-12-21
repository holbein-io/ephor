import { apiClient } from './client';
import { SbomMetadata } from '../../types';

export const sbomService = {
  async getMetadata(imageReference: string): Promise<SbomMetadata> {
    return apiClient.get('/sbom/metadata', { image_reference: imageReference });
  },

  getDownloadUrl(imageReference: string): string {
    return `/api/v1/sbom/download?image_reference=${encodeURIComponent(imageReference)}`;
  },
};
