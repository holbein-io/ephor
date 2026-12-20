import { apiClient } from './client';

export interface DirectoryCapabilities {
  provider: string;
  user_search_enabled: boolean;
  strict_assignment: boolean;
  user_sync_enabled: boolean;
}

export interface KnownUserDto {
  username: string;
  email: string;
  display_name: string;
  groups_csv: string;
  first_seen_at: string;
  last_seen_at: string;
}

export const usersService = {
  async getCapabilities(): Promise<DirectoryCapabilities> {
    return apiClient.get('/users/capabilities');
  },

  async searchUsers(query: string, limit = 10): Promise<KnownUserDto[]> {
    return apiClient.get(`/users/search?q=${encodeURIComponent(query)}&limit=${limit}`);
  },
};
