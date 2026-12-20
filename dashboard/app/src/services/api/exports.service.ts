import { apiClient } from './client';
import { Export, ExportRecordType } from '../../types';

export const exportsService = {
  async of(recordType: ExportRecordType, recordId: number): Promise<Export[]> {
    return apiClient.get(`/exports?record_type=${recordType}&record_id=${recordId}`);
  },

  async retry(id: number): Promise<{ queued: number }> {
    return apiClient.post(`/exports/${id}/retry`, {});
  }
};
