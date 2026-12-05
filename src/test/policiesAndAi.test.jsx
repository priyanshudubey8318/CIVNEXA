import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ToastProvider } from '../context/ToastContext';
import PoliciesPage from '../pages/PoliciesPage';
import { AiAssistantPage } from '../pages/ai/AiAssistantPage';
import { policyService } from '../services/policyService';
import { aiService } from '../services/aiService';

const mockUserRef = { current: { id: 1, name: 'Student User', role: 'STUDENT' } };

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ currentUser: mockUserRef.current }),
}));

vi.mock('../services/policyService', () => ({
  policyService: {
    getAllPolicies: vi.fn(),
    downloadAllHandbooks: vi.fn(),
    downloadSinglePolicy: vi.fn(),
    createPolicy: vi.fn(),
    updatePolicy: vi.fn(),
    deletePolicy: vi.fn(),
    uploadPolicyFile: vi.fn(),
  },
}));

vi.mock('../services/aiService', () => ({
  aiService: {
    getKnowledgeDocuments: vi.fn(),
    askAssistant: vi.fn(),
    uploadKnowledgeDocument: vi.fn(),
    updateKnowledgeDocument: vi.fn(),
    deleteKnowledgeDocument: vi.fn(),
  },
}));

const SAMPLE_POLICIES = [
  {
    id: 1,
    documentCode: 'DOC-POLICY-001',
    title: 'CIVNEXA Student Code of Conduct & Academic Integrity Handbook',
    category: 'STUDENT_HANDBOOK',
    version: 'v4.2',
    effectiveDate: '2026-08-01',
    summary: 'Governs academic honesty and campus decorum.',
    content: 'Section 1: Full academic integrity rules and sanctions.',
    checksumSha256: 'abc1234567890def',
  },
];

describe('PoliciesPage & AiAssistantPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUserRef.current = { id: 1, name: 'Student User', role: 'STUDENT' };
    policyService.getAllPolicies.mockResolvedValue(SAMPLE_POLICIES);
    policyService.downloadAllHandbooks.mockResolvedValue(true);
    aiService.getKnowledgeDocuments.mockResolvedValue(SAMPLE_POLICIES);
  });

  it('opens Policy Reader modal on View Policy and downloads handbook on Download All Handbooks', async () => {
    render(
      <MemoryRouter>
        <ToastProvider>
          <PoliciesPage />
        </ToastProvider>
      </MemoryRouter>
    );

    expect(await screen.findByText('CIVNEXA Student Code of Conduct & Academic Integrity Handbook')).toBeDefined();
    expect(screen.queryByText('Add Policy')).toBeNull();
    expect(screen.queryByText('Upload File')).toBeNull();

    fireEvent.click(screen.getByText('View Policy'));
    expect(await screen.findByText('Section 1: Full academic integrity rules and sanctions.')).toBeDefined();
    expect(screen.getByText('Download This Policy')).toBeDefined();

    fireEvent.click(screen.getByText('Download All Handbooks'));
    await waitFor(() => {
      expect(policyService.downloadAllHandbooks).toHaveBeenCalledTimes(1);
    });
  });

  it('shows Admin Policy CRUD buttons only for SUPER_ADMIN', async () => {
    mockUserRef.current = { id: 2, name: 'Super Admin', role: 'SUPER_ADMIN' };
    render(
      <MemoryRouter>
        <ToastProvider>
          <PoliciesPage />
        </ToastProvider>
      </MemoryRouter>
    );

    expect(await screen.findByText('Add Policy')).toBeDefined();
    expect(screen.getByText('Upload File')).toBeDefined();
    expect(screen.getByText('Edit')).toBeDefined();
    expect(screen.getByText('Delete')).toBeDefined();
  });

  it('hides Upload Policy / Handbook from STUDENT and answers complaint tutorial in AiAssistantPage', async () => {
    aiService.askAssistant.mockResolvedValue({
      question: 'tell me about how to complaint',
      answer: '1. Click Raise a Grievance in the sidebar.\n2. Fill category and details.\n3. Submit and track in My Complaints.',
      grounded: true,
      citations: [{ documentTitle: 'CIVNEXA Platform User Guide', section: 'PLATFORM_GUIDE', excerpt: 'Click Raise a Grievance' }],
    });

    render(
      <MemoryRouter>
        <AiAssistantPage />
      </MemoryRouter>
    );

    expect(await screen.findByText('Active Knowledge Base')).toBeDefined();
    expect(screen.queryByText('Upload Policy / Handbook')).toBeNull();

    const input = screen.getByPlaceholderText(/Ask a question/i);
    fireEvent.change(input, { target: { value: 'tell me about how to complaint' } });
    fireEvent.submit(input.closest('form'));

    expect(await screen.findByText(/Click Raise a Grievance in the sidebar/i)).toBeDefined();
    expect(screen.getAllByText('Grounded in Institutional Knowledge').length).toBeGreaterThanOrEqual(1);
  });
});
