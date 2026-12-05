import { apiClient } from './apiClient';

const triggerBlobDownload = (blob, filename) => {
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', filename);
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
};

export const policyService = {
  async getAllPolicies() {
    const response = await apiClient.get('/policies');
    return response.data?.data || response.data || [];
  },

  async getPolicyById(id) {
    const response = await apiClient.get(`/policies/${id}`);
    return response.data?.data || response.data;
  },

  async createPolicy(data) {
    const response = await apiClient.post('/policies', data);
    return response.data?.data || response.data;
  },

  async uploadPolicyFile(formData) {
    const response = await apiClient.post('/policies/upload', formData, {
      headers: {
        'Content-Type': 'multipart/form-data',
      },
    });
    return response.data?.data || response.data;
  },

  async updatePolicy(id, data) {
    const response = await apiClient.put(`/policies/${id}`, data);
    return response.data?.data || response.data;
  },

  async deletePolicy(id) {
    const response = await apiClient.delete(`/policies/${id}`);
    return response.data?.data || response.data;
  },

  async downloadAllHandbooks() {
    const payload = await apiClient.get('/policies/handbook/download', {
      responseType: 'blob',
    });
    const raw = payload instanceof Blob ? payload : payload?.data ?? payload;
    const blob = raw instanceof Blob
      ? raw
      : new Blob([raw], { type: 'text/plain;charset=utf-8' });
    triggerBlobDownload(blob, 'CIVNEXA-Institutional-Policies-Handbook.txt');
    return true;
  },

  async downloadSinglePolicy(policy) {
    const filename = `${policy.documentCode || 'CIVNEXA-Policy'}.txt`;
    const payload = await apiClient.get(`/policies/${policy.id}/download`, {
      responseType: 'blob',
    });
    const raw = payload instanceof Blob ? payload : payload?.data ?? payload;
    const blob = raw instanceof Blob
      ? raw
      : new Blob([raw], { type: 'text/plain;charset=utf-8' });
    triggerBlobDownload(blob, filename);
    return true;
  },
};
