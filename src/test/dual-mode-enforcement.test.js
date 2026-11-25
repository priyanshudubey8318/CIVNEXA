import { describe, it, expect, vi, beforeEach } from 'vitest';
import caseService from '../services/caseService';
import hearingService from '../services/hearingService';
import counselingService from '../services/counselingService';
import appealService from '../services/appealService';
import evidenceService from '../services/evidenceService';
import adminService from '../services/adminService';
import * as apiClientModule from '../services/apiClient';
import * as envModule from '../services/environment';

describe('Phase 2 Dual-Mode Persistence Enforcement', () => {
  beforeEach(() => {
    // Explicitly simulate real application runtime: mock mode is FALSE
    vi.spyOn(envModule, 'isExplicitMockMode').mockReturnValue(false);
  });

  it('rejects case creation when unauthenticated without silent fallback', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      caseService.createCase({
        student: { id: 1, name: 'Alice', rollNo: '22CSE001' },
        title: 'Unauthorized Case',
        description: 'Testing unauthenticated creation rejection',
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('rejects grievance creation when unauthenticated without silent fallback', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      caseService.createGrievance({
        subject: 'Unauthorized Grievance',
        description: 'Testing unauthenticated grievance rejection',
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('rejects hearing scheduling when unauthenticated without silent fallback', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      hearingService.scheduleHearing({
        caseId: 'CX-2026-0001',
        date: '2026-12-01',
        time: '10:00',
        venue: 'Room 101',
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('rejects counseling referral when unauthenticated without silent fallback', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      counselingService.createReferral({
        caseId: 'CX-2026-0001',
        reason: 'Mental wellness check',
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('rejects appeal submission when unauthenticated without silent fallback', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      appealService.submitAppeal({
        caseId: '1',
        caseNumber: 'CX-2026-0001',
        grounds: ['PROCEDURAL_DEFECT'],
        explanation: 'Grounds explanation that exceeds the twenty characters requirement.',
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('propagates backend network/server errors on case creation when backend is offline', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue('valid-jwt-token');
    vi.spyOn(apiClientModule.apiClient, 'post').mockRejectedValue(
      new Error('Unable to connect to CIVNEXA authentication service.')
    );

    await expect(
      caseService.createCase({
        student: { id: 1, name: 'Alice', rollNo: '22CSE001' },
        title: 'Offline Backend Case',
        description: 'Incident occurred during offline test simulation',
      })
    ).rejects.toThrow(/Unable to connect to CIVNEXA/i);
  });

  it('propagates backend network/server errors on hearing scheduling when backend is offline', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue('valid-jwt-token');
    vi.spyOn(apiClientModule.apiClient, 'post').mockRejectedValue(
      new Error('Connection refused: backend service unavailable.')
    );

    await expect(
      hearingService.scheduleHearing({
        caseId: 'CX-2026-0001',
        date: '2026-12-01',
        time: '10:00',
        venue: 'Room 101',
      })
    ).rejects.toThrow(/Connection refused/i);
  });

  it('propagates backend network/server errors on counseling referral when backend is offline', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue('valid-jwt-token');
    vi.spyOn(apiClientModule.apiClient, 'post').mockRejectedValue(
      new Error('Backend counseling microservice offline.')
    );

    await expect(
      counselingService.createReferral({
        caseId: 'CX-2026-0001',
        reason: 'Exam anxiety referral',
      })
    ).rejects.toThrow(/counseling microservice offline/i);
  });

  it('propagates backend network/server errors on appeal submission when backend is offline', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue('valid-jwt-token');
    vi.spyOn(apiClientModule.apiClient, 'post').mockRejectedValue(
      new Error('HTTP 503 Service Unavailable')
    );

    await expect(
      appealService.submitAppeal({
        caseId: '1',
        caseNumber: 'CX-2026-0001',
        grounds: ['PROCEDURAL_DEFECT'],
        explanation: 'Detailed ground explanation statement for offline testing purposes.',
      })
    ).rejects.toThrow(/503/i);
  });

  it('rejects evidence upload when unauthenticated', async () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    await expect(
      evidenceService.uploadEvidenceFile({
        caseId: 'CX-2026-0001',
        file: new File(['dummy'], 'test.pdf', { type: 'application/pdf' }),
      })
    ).rejects.toThrow(/Authentication required/i);
  });

  it('rejects admin user creation when unauthenticated', () => {
    vi.spyOn(apiClientModule, 'getAuthToken').mockReturnValue(null);

    expect(() => {
      adminService.createUser({
        name: 'New Faculty',
        email: 'faculty.new@civnexa.edu',
        role: 'FACULTY',
      });
    }).toThrow(/Authentication required/i);
  });
});
