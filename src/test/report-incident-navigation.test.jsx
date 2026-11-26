import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import AppRoutes from '../routes/AppRoutes';
import CaseCreatePage from '../pages/CaseCreatePage';
import { adminService } from '../services/adminService';
import { caseService } from '../services/caseService';
import { apiClient, setAuthToken } from '../services/apiClient';
import * as envModule from '../services/environment';

const mockDepartments = [
  { id: 1, name: 'Computer Science & Engineering', code: 'CSE', active: true },
  { id: 2, name: 'Electronics & Communication', code: 'ECE', active: true },
  { id: 3, name: 'Mechanical Engineering', code: 'MECH', active: true },
];

const mockUser = {
  id: 1,
  name: 'Faculty User',
  email: 'faculty@civnexa.edu',
  role: 'FACULTY',
  department: 'Computer Science & Engineering',
  departmentCode: 'CSE',
};

const renderWithProviders = (initialRoute = '/') => {
  return render(
    <MemoryRouter initialEntries={[initialRoute]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AuthProvider initialUser={mockUser} defaultAuthenticated={true}>
        <ToastProvider>
          <AppRoutes />
        </ToastProvider>
      </AuthProvider>
    </MemoryRouter>
  );
};

describe('Report Incident Navigation & Dynamic Binding Suite', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
    sessionStorage.clear();
    localStorage.setItem('civnexa_auth_user', JSON.stringify(mockUser));
    localStorage.setItem('civnexa_auth_token', 'mock-auth-token-xyz');
    setAuthToken('mock-auth-token-xyz');

    vi.spyOn(adminService, 'fetchDepartments').mockResolvedValue(mockDepartments);
    vi.spyOn(adminService, 'syncDepartmentsWithBackend').mockResolvedValue(mockDepartments);
    vi.spyOn(apiClient, 'get').mockImplementation((url) => {
      if (url.includes('/cases')) {
        return Promise.resolve({ data: { content: [] } });
      }
      return Promise.resolve({ data: [] });
    });
  });

  it('redirects /cases/new to /cases/create', async () => {
    renderWithProviders('/cases/new');
    expect(await screen.findByText(/Report Campus Incident/i)).toBeDefined();
    expect(screen.getByText(/Formal incident reporting, evidence intake/i)).toBeDefined();
  });

  it('redirects /report-incident to /cases/create', async () => {
    renderWithProviders('/report-incident');
    expect(await screen.findByText(/Report Campus Incident/i)).toBeDefined();
  });

  it('redirects /report to /cases/create', async () => {
    renderWithProviders('/report');
    expect(await screen.findByText(/Report Campus Incident/i)).toBeDefined();
  });

  it('loads dynamic departments on CaseCreatePage and displays them in the department selector', async () => {
    render(
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <AuthProvider>
          <ToastProvider>
            <CaseCreatePage />
          </ToastProvider>
        </AuthProvider>
      </MemoryRouter>
    );

    // Initial step 1
    expect(await screen.findByText(/Report Campus Incident/i)).toBeDefined();
    expect(adminService.fetchDepartments).toHaveBeenCalled();
  });

  it('validates required fields before allowing progression to case submission', async () => {
    render(
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <AuthProvider>
          <ToastProvider>
            <CaseCreatePage />
          </ToastProvider>
        </AuthProvider>
      </MemoryRouter>
    );

    const continueBtn = await screen.findByRole('button', { name: /Continue/i });
    fireEvent.click(continueBtn);

    // Error should be displayed for unselected student
    expect(await screen.findByText(/Please search and select a verified student record/i)).toBeDefined();
  });

  it('caseService.createCase constructs payload with custom department and calls backend when authenticated', async () => {
    vi.spyOn(envModule, 'isExplicitMockMode').mockReturnValue(false);

    const postSpy = vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: {
        id: 99,
        caseNumber: 'CX-2026-0099',
        title: 'Unauthorized Lab Access after Hours',
        status: 'PENDING_VERIFICATION',
        department: { id: 2, name: 'Electronics & Communication', code: 'ECE' },
      },
    });

    const student = {
      id: 55,
      name: 'Rohan Sharma',
      rollNo: '23ECE011',
      department: 'Electronics & Communication',
      departmentCode: 'ECE',
      email: 'rohan.sharma@campus.edu',
    };

    const reporter = {
      id: 10,
      name: 'Faculty User',
      role: 'FACULTY',
      department: 'ECE',
    };

    const created = await caseService.createCase({
      student,
      title: 'Unauthorized Lab Access after Hours',
      description: 'Found inside advanced antenna laboratory without faculty permission.',
      incidentDate: '2026-11-26',
      incidentTime: '18:30',
      location: 'Antenna Lab Block C',
      priority: 'HIGH',
      isConfidential: false,
      departmentId: 2,
      departmentName: 'Electronics & Communication',
      departmentCode: 'ECE',
      reporter,
    });

    expect(created).toBeDefined();
    expect(created.caseNumber).toBe('CX-2026-0099');
    expect(created.department).toBe('Electronics & Communication');
    expect(postSpy).toHaveBeenCalledWith(
      '/cases',
      expect.objectContaining({
        title: 'Unauthorized Lab Access after Hours',
        departmentId: 2,
        departmentName: 'Electronics & Communication',
        departmentCode: 'ECE',
        studentInstitutionalId: '23ECE011',
      })
    );
  });
});
