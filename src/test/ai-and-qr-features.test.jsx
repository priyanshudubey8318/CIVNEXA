import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import StudentDigitalIdPage from '../pages/student/StudentDigitalIdPage';
import QrScannerPage from '../pages/qr/QrScannerPage';
import CaseCreatePage from '../pages/CaseCreatePage';
import AiAssistantPage from '../pages/ai/AiAssistantPage';
import AiComplaintClassifier from '../components/ai/AiComplaintClassifier';
import { qrService } from '../services/qrService';
import { aiService } from '../services/aiService';
import adminService from '../services/adminService';

const qrMocks = vi.hoisted(() => ({
  start: vi.fn(),
  stop: vi.fn().mockResolvedValue(undefined),
  clear: vi.fn(),
  scanFile: vi.fn(),
  getCameras: vi.fn().mockResolvedValue([{ id: 'cam-1', label: 'Back Camera' }]),
}));

vi.mock('html5-qrcode', () => ({
  Html5Qrcode: class MockHtml5Qrcode {
    static getCameras = qrMocks.getCameras;
    isScanning = false;
    start = (...args) => {
      this.isScanning = true;
      return qrMocks.start(...args);
    };
    stop = (...args) => {
      this.isScanning = false;
      return qrMocks.stop(...args);
    };
    clear = qrMocks.clear;
    scanFile = qrMocks.scanFile;
  },
}));

vi.mock('../services/qrService', () => ({
  qrService: {
    getStudentCard: vi.fn(),
    verifyStudentQr: vi.fn(),
    verifyCaseQr: vi.fn(),
    verifyEvidenceCustody: vi.fn(),
    recordEvidenceCustodyAction: vi.fn(),
  },
}));

vi.mock('../services/aiService', () => ({
  aiService: {
    classifyComplaint: vi.fn(),
    detectDuplicates: vi.fn(),
    askAssistant: vi.fn(),
    getKnowledgeDocuments: vi.fn(),
    uploadKnowledgeDocument: vi.fn(),
  },
}));

const mockStudent = {
  id: 101,
  userReference: 'STU-2026-99001',
  name: 'Aarav Sharma',
  email: 'aarav.sharma@institution.edu',
  role: 'STUDENT',
  status: 'ACTIVE',
};

const renderWithProviders = (ui, user = mockStudent) => {
  window.sessionStorage.setItem('civnexa_auth_session', 'active');
  window.sessionStorage.setItem('civnexa_current_user', JSON.stringify(user));

  return render(
    <MemoryRouter>
      <AuthProvider defaultAuthenticated={true}>
        <ToastProvider>{ui}</ToastProvider>
      </AuthProvider>
    </MemoryRouter>
  );
};

describe('CIVNEXA AI Intelligence & Real QR Scanner Components', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  // 1. Student Digital Identity Card
  describe('Student Digital ID Card', () => {
    it('renders student digital identity card with details and QR code SVG', async () => {
      qrService.getStudentCard.mockResolvedValueOnce({
        qrToken: 'DIGI-STU-A1B2C3D4E5F6',
        userReference: 'STU-2026-99001',
        fullName: 'Aarav Sharma',
        rollNumber: '2026-CSE-042',
        department: 'Computer Science & Engineering',
        status: 'ACTIVE',
        issuedAt: new Date().toISOString(),
        revoked: false,
      });

      renderWithProviders(<StudentDigitalIdPage />);

      expect(await screen.findByText('Student Digital Identity Card')).toBeDefined();
      expect(await screen.findByText('Aarav Sharma')).toBeDefined();
      expect(screen.getByText('2026-CSE-042')).toBeDefined();
      expect(screen.getByText('Computer Science & Engineering')).toBeDefined();
      expect(screen.getByText('ACTIVE')).toBeDefined();

      // Check QR SVG presence
      const svg = document.querySelector('svg');
      expect(svg).toBeDefined();
    });
  });

  // 2. Real QR Scanner with Camera, File Scan, and Manual Fallback
  describe('Staff QR Scanner', () => {
    it('renders camera controls, image upload button, and manual token/roll fallback input', async () => {
      renderWithProviders(<QrScannerPage />);

      expect(screen.getByText('Institutional QR Scanner')).toBeDefined();
      expect(screen.getByRole('button', { name: /Start Camera Scanner/i })).toBeDefined();
      expect(screen.getByRole('button', { name: /Scan QR Image File/i })).toBeDefined();
      expect(screen.getByPlaceholderText(/e\.g\. DIGI-STU-/i)).toBeDefined();
    });

    it('verifies student token when entered via manual fallback', async () => {
      qrService.verifyStudentQr.mockResolvedValueOnce({
        valid: true,
        userReference: 'STU-2026-99001',
        studentName: 'Aarav Sharma',
        rollNumber: '2026-CSE-042',
        department: 'Computer Science',
        role: 'STUDENT',
        status: 'ACTIVE',
        conductStanding: 'Good Standing (No Recorded Incidents)',
        activeCasesCount: 0,
        message: 'Student identity successfully verified and authenticated.',
      });

      renderWithProviders(<QrScannerPage />);

      const input = screen.getByPlaceholderText(/e\.g\. DIGI-STU-/i);
      const submitBtn = screen.getByRole('button', { name: /Verify Token/i });

      fireEvent.change(input, { target: { value: 'DIGI-STU-TEST123456' } });
      fireEvent.click(submitBtn);

      expect(await screen.findByText('Verification Successful')).toBeDefined();
      expect(screen.getByText('Aarav Sharma')).toBeDefined();
      expect(screen.getByText('2026-CSE-042')).toBeDefined();
      expect(screen.getByText(/Good Standing/i)).toBeDefined();
    });

    it('starts live camera scanner, handles decoded QR callback, and stops camera on unmount', async () => {
      let decodedCallback = null;
      qrMocks.start.mockImplementationOnce(async (_cam, _cfg, onSuccess) => {
        decodedCallback = onSuccess;
      });
      qrService.verifyStudentQr.mockResolvedValueOnce({
        valid: true,
        userReference: 'STU-2026-99001',
        studentName: 'Meera Krishnan',
        rollNumber: '2026-CS-101',
        department: 'Computer Science',
        role: 'STUDENT',
        status: 'ACTIVE',
        conductStanding: 'Good Standing (No Recorded Incidents)',
        activeCasesCount: 0,
        message: 'Student identity successfully verified and authenticated.',
      });

      const originalMediaStreamTrack = globalThis.MediaStreamTrack;
      globalThis.MediaStreamTrack = function () {};
      if (!navigator.mediaDevices) {
        Object.defineProperty(navigator, 'mediaDevices', { value: {}, configurable: true });
      }

      const { unmount } = renderWithProviders(<QrScannerPage />);

      fireEvent.click(screen.getByRole('button', { name: /Start Camera Scanner/i }));

      await waitFor(() => {
        expect(qrMocks.start).toHaveBeenCalledTimes(1);
      });
      expect(await screen.findByRole('button', { name: /Stop Camera/i })).toBeDefined();

      // Simulate Html5Qrcode decoding a real QR token
      await decodedCallback('DIGI-STU-LIVE999');

      expect(await screen.findByText('Verification Successful')).toBeDefined();
      expect(screen.getByText('Meera Krishnan')).toBeDefined();
      expect(qrService.verifyStudentQr).toHaveBeenCalledWith('DIGI-STU-LIVE999');
      expect(qrMocks.stop).toHaveBeenCalled();

      // Verify unmount cleanup also invokes stop when active
      qrMocks.start.mockResolvedValueOnce(undefined);
      fireEvent.click(screen.getByRole('button', { name: /Start Camera Scanner/i }));
      await waitFor(() => {
        expect(qrMocks.start).toHaveBeenCalledTimes(2);
      });
      const stopCallsBeforeUnmount = qrMocks.stop.mock.calls.length;
      unmount();
      await waitFor(() => {
        expect(qrMocks.stop.mock.calls.length).toBeGreaterThan(stopCallsBeforeUnmount);
      });

      globalThis.MediaStreamTrack = originalMediaStreamTrack;
    });

    it('scans uploaded QR image file and displays rejection for invalid token', async () => {
      qrMocks.scanFile.mockResolvedValueOnce('DIGI-STU-INVALID-000');
      qrService.verifyStudentQr.mockResolvedValueOnce({
        valid: false,
        message: 'Unrecognized or invalid student identity QR token.',
      });

      renderWithProviders(<QrScannerPage />);

      const fileInput = screen.getByLabelText(/Upload QR Image File/i);
      const fakeFile = new File(['png-bytes'], 'student-qr.png', { type: 'image/png' });
      fireEvent.change(fileInput, { target: { files: [fakeFile] } });

      await waitFor(() => {
        expect(qrMocks.scanFile).toHaveBeenCalledWith(fakeFile, false);
      });
      expect(await screen.findByText('Verification Rejected')).toBeDefined();
      expect(screen.getByText(/Unrecognized or invalid student identity QR token/i)).toBeDefined();
    });
  });

  // 3. AI Institutional Assistant RAG
  describe('Institutional AI Assistant', () => {
    it('renders assistant query interface and displays grounded answers with citations', async () => {
      aiService.getKnowledgeDocuments.mockResolvedValueOnce([
        { id: 1, title: 'Student Handbook 2026', category: 'HANDBOOK', checksumSha256: 'abc123456789' },
      ]);

      aiService.askAssistant.mockResolvedValueOnce({
        question: 'What is the anti-ragging policy?',
        answer: 'Ragging is strictly prohibited on campus with zero tolerance under institutional bylaws.',
        grounded: true,
        citations: [
          { documentTitle: 'Anti-Ragging Regulations', section: 'Section 1', excerpt: 'Zero tolerance across campus.' },
        ],
      });

      renderWithProviders(<AiAssistantPage />);

      expect(await screen.findByText('Institutional AI Assistant')).toBeDefined();
      expect(await screen.findByText('Student Handbook 2026')).toBeDefined();

      const input = screen.getByPlaceholderText(/Ask a question/i);
      const askBtn = screen.getByRole('button', { name: /Ask/i });

      fireEvent.change(input, { target: { value: 'What is the anti-ragging policy?' } });
      fireEvent.click(askBtn);

      expect(await screen.findByText(/Ragging is strictly prohibited on campus/i)).toBeDefined();
      expect(screen.getAllByText(/Grounded in Institutional Knowledge/i).length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText(/\[Anti-Ragging Regulations\]/i)).toBeDefined();
    });
  });

  // 4. AI Complaint Classifier
  describe('AI Complaint Classifier', () => {
    it('analyzes complaint text and emits suggestion to parent form', async () => {
      aiService.classifyComplaint.mockResolvedValueOnce({
        suggestedCategory: 'ACADEMIC_INTEGRITY',
        suggestedDepartment: 'Academic Affairs',
        suggestedPriority: 'HIGH',
        confidence: 0.92,
        reasoning: 'Midterm exam cheating detected.',
        humanConfirmationRequired: true,
      });
      aiService.detectDuplicates.mockResolvedValueOnce([]);

      const onApply = vi.fn();
      renderWithProviders(
        <AiComplaintClassifier
          title="Exam cheating in Hall 4"
          description="Student used cell phone during exam"
          onApplySuggestion={onApply}
        />
      );

      const analyzeBtn = screen.getByRole('button', { name: /Analyze Complaint with AI/i });
      fireEvent.click(analyzeBtn);

      expect(await screen.findByText(/Suggested Category: ACADEMIC_INTEGRITY/i)).toBeDefined();
      expect(screen.getByText(/HIGH/i)).toBeDefined();
      expect(screen.getByText(/92%/i)).toBeDefined();

      const applyBtn = screen.getByRole('button', { name: /Apply Recommendation/i });
      fireEvent.click(applyBtn);

      expect(onApply).toHaveBeenCalledWith(
        expect.objectContaining({
          suggestedCategory: 'ACADEMIC_INTEGRITY',
          suggestedPriority: 'HIGH',
        })
      );
    });
  });

  // 5. QR-to-Incident Auto-Fill in CaseCreatePage
  describe('QR-to-Incident Auto-Fill (/cases/create)', () => {
    it('auto-fills Step 1 & Step 2 from Scan Student QR modal and stops camera on close', async () => {
      vi.spyOn(adminService, 'fetchDepartments').mockResolvedValueOnce([
        { id: 1, code: 'MCA', name: 'MCA', status: 'ACTIVE' },
        { id: 2, code: 'CSE', name: 'Computer Science & Engineering', status: 'ACTIVE' },
      ]);

      qrMocks.scanFile.mockResolvedValueOnce('DIGI-STU-AUTOFILL-1');
      qrService.verifyStudentQr.mockResolvedValueOnce({
        valid: true,
        studentId: 77,
        userReference: 'STU-2026-77001',
        studentName: 'Riya Deshmukh',
        rollNumber: '2026-CSE-077',
        enrollmentNumber: 'ENR-2026-77',
        email: 'riya.deshmukh@civnexa.edu',
        departmentId: 2,
        departmentCode: 'CSE',
        department: 'Computer Science & Engineering',
        role: 'STUDENT',
        status: 'ACTIVE',
        conductStanding: 'Good Standing (No Recorded Incidents)',
        activeCasesCount: 0,
        message: 'Student identity successfully verified and authenticated.',
      });

      const originalMediaStreamTrack = globalThis.MediaStreamTrack;
      globalThis.MediaStreamTrack = function () {};
      if (!navigator.mediaDevices) {
        Object.defineProperty(navigator, 'mediaDevices', { value: {}, configurable: true });
      }

      renderWithProviders(<CaseCreatePage />, { ...mockStudent, role: 'FACULTY' });

      // Open QR scanner modal
      fireEvent.click(screen.getByRole('button', { name: /Scan Student QR/i }));
      expect(await screen.findByText('Scan Student Digital ID QR')).toBeDefined();

      // Start camera then close modal to verify cleanup
      qrMocks.start.mockResolvedValueOnce(undefined);
      fireEvent.click(screen.getByRole('button', { name: /Start Camera Scanner/i }));
      await waitFor(() => {
        expect(qrMocks.start).toHaveBeenCalled();
      });
      const stopBeforeClose = qrMocks.stop.mock.calls.length;
      fireEvent.click(screen.getByRole('button', { name: /Cancel/i }));
      await waitFor(() => {
        expect(qrMocks.stop.mock.calls.length).toBeGreaterThan(stopBeforeClose);
      });

      // Reopen and scan QR image file
      fireEvent.click(screen.getByRole('button', { name: /Scan Student QR/i }));
      const fileInput = await screen.findByLabelText(/Upload Student QR Image/i);
      const fakeFile = new File(['qr-img'], 'riya-qr.png', { type: 'image/png' });
      fireEvent.change(fileInput, { target: { files: [fakeFile] } });

      // Step 1 displays verified student details
      expect(await screen.findByText('Riya Deshmukh')).toBeDefined();
      expect(screen.getByText('2026-CSE-077')).toBeDefined();

      // Advance to Step 2 and verify department is pre-selected to CSE (id: 2)
      fireEvent.click(screen.getByRole('button', { name: /Continue/i }));
      const deptSelect = await screen.findByLabelText(/Academic Department/i);
      expect(deptSelect.value).toBe('2');

      globalThis.MediaStreamTrack = originalMediaStreamTrack;
    });

    it('navigates from /scanner "Report Incident for this Student" and auto-fills /cases/create', async () => {
      vi.spyOn(adminService, 'fetchDepartments').mockResolvedValueOnce([
        { id: 1, code: 'MCA', name: 'MCA', status: 'ACTIVE' },
        { id: 2, code: 'CSE', name: 'Computer Science & Engineering', status: 'ACTIVE' },
      ]);
      qrService.verifyStudentQr.mockResolvedValueOnce({
        valid: true,
        studentId: 88,
        userReference: 'STU-2026-88001',
        studentName: 'Kabir Verma',
        rollNumber: '2026-CSE-088',
        departmentId: 2,
        departmentCode: 'CSE',
        department: 'Computer Science & Engineering',
        role: 'STUDENT',
        status: 'ACTIVE',
        conductStanding: 'Good Standing (No Recorded Incidents)',
        activeCasesCount: 0,
        message: 'Student identity successfully verified and authenticated.',
      });

      window.sessionStorage.setItem('civnexa_auth_session', 'active');
      window.sessionStorage.setItem('civnexa_current_user', JSON.stringify({ ...mockStudent, role: 'FACULTY' }));

      render(
        <MemoryRouter initialEntries={['/scanner']}>
          <AuthProvider defaultAuthenticated={true}>
            <ToastProvider>
              <Routes>
                <Route path="/scanner" element={<QrScannerPage />} />
                <Route path="/cases/create" element={<CaseCreatePage />} />
              </Routes>
            </ToastProvider>
          </AuthProvider>
        </MemoryRouter>
      );

      fireEvent.change(screen.getByPlaceholderText(/e\.g\. DIGI-STU-/i), {
        target: { value: 'DIGI-STU-KABIR88' },
      });
      fireEvent.click(screen.getByRole('button', { name: /Verify Token/i }));

      const reportBtn = await screen.findByRole('button', { name: /Report Incident for this Student/i });
      fireEvent.click(reportBtn);

      expect(await screen.findByText('Kabir Verma')).toBeDefined();
      expect(screen.getByText('2026-CSE-088')).toBeDefined();

      fireEvent.click(screen.getByRole('button', { name: /Continue/i }));
      const deptSelect = await screen.findByLabelText(/Academic Department/i);
      expect(deptSelect.value).toBe('2');
    });
  });
});
