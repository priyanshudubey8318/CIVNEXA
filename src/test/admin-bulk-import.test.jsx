import React from 'react';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import { UserManagementPage } from '../pages/admin/UserManagementPage';
import adminService from '../services/adminService';
import { apiClient, setAuthToken } from '../services/apiClient';
import * as envModule from '../services/environment';

describe('Admin Bulk User Import Integration Tests', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  it('adminService.importUsersFile posts multipart file to backend and normalizes response', async () => {
    setAuthToken('mock-admin-token');

    const mockBackendResponse = {
      success: true,
      data: {
        fileName: 'students.csv',
        fileChecksum: 'abc123sha256',
        totalRows: 3,
        successCount: 2,
        failureCount: 1,
        errors: [
          { rowNumber: 3, identifier: 'dup@civnexa.edu', reason: 'Email is already registered' }
        ],
        importedUsers: [
          { id: 101, name: 'Alice', email: 'alice@civnexa.edu' },
          { id: 102, name: 'Bob', email: 'bob@civnexa.edu' }
        ]
      }
    };

    const postSpy = vi.spyOn(apiClient, 'post').mockResolvedValue(mockBackendResponse);

    const testFile = new File(['name,email\nAlice,alice@civnexa.edu\n'], 'students.csv', { type: 'text/csv' });
    const result = await adminService.importUsersFile(testFile);

    expect(postSpy).toHaveBeenCalledWith('/admin/imports', expect.any(FormData), {
      headers: { 'Content-Type': undefined }
    });

    expect(result.totalRows).toBe(3);
    expect(result.successfulRows).toBe(2);
    expect(result.failedRows).toBe(1);
    expect(result.checksumSha256).toBe('abc123sha256');
    expect(result.errors).toHaveLength(1);
    expect(result.errors[0]).toContain('Row 3 (dup@civnexa.edu): Email is already registered');
  });

  it('adminService.importUsersFile throws when unauthenticated in real mode', async () => {
    setAuthToken(null);
    vi.spyOn(envModule, 'isExplicitMockMode').mockReturnValue(false);
    const testFile = new File(['dummy'], 'test.csv', { type: 'text/csv' });
    await expect(adminService.importUsersFile(testFile)).rejects.toThrow('Authentication required for bulk user import.');
  });

  it('UserManagementPage opens bulk import modal and handles import submission and summary display', async () => {
    setAuthToken('mock-admin-token');

    const adminUser = {
      id: 1,
      userReference: 'ADM-ROOT-001',
      name: 'Super Admin',
      email: 'admin@civnexa.edu',
      role: 'SUPER_ADMIN',
      status: 'ACTIVE'
    };
    window.sessionStorage.setItem('civnexa_token', 'mock-admin-token');
    window.sessionStorage.setItem('civnexa_current_user', JSON.stringify(adminUser));
    window.sessionStorage.setItem('civnexa_auth_session', 'active');

    vi.spyOn(adminService, 'fetchUsers').mockResolvedValue({
      content: [adminUser],
      totalElements: 1,
      totalPages: 1,
      page: 0,
      size: 20
    });
    vi.spyOn(adminService, 'getDepartments').mockResolvedValue([
      { id: 1, code: 'CSE', name: 'Computer Science', status: 'ACTIVE' }
    ]);
    vi.spyOn(adminService, 'getPendingRegistrations').mockResolvedValue([]);

    const importSpy = vi.spyOn(adminService, 'importUsersFile').mockResolvedValue({
      success: true,
      totalRows: 2,
      successfulRows: 2,
      failedRows: 0,
      checksumSha256: 'checksum-hash-789',
      errors: [],
      importedUsers: []
    });

    render(
      <MemoryRouter>
        <AuthProvider>
          <ToastProvider>
            <UserManagementPage />
          </ToastProvider>
        </AuthProvider>
      </MemoryRouter>
    );

    // Click Bulk Import button
    const bulkImportBtn = await screen.findByRole('button', { name: /Bulk Import/i });
    fireEvent.click(bulkImportBtn);

    // Verify modal title appears
    expect(screen.getByText('Bulk Institutional User Import')).toBeTruthy();

    // Select a file
    const fileInput = screen.getByLabelText(/Select Roster File/i);
    const fakeFile = new File(['name,email\nStudent 1,s1@civnexa.edu\n'], 'roster.csv', { type: 'text/csv' });
    fireEvent.change(fileInput, { target: { files: [fakeFile] } });

    // Click Upload & Import (or submit form)
    const uploadBtn = screen.getByRole('button', { name: /Upload & Import/i });
    fireEvent.submit(uploadBtn.closest('form'));

    // Verify summary is rendered
    await waitFor(() => {
      expect(importSpy).toHaveBeenCalled();
      expect(screen.getByText('Bulk Import Processed Successfully')).toBeTruthy();
      expect(screen.getByText('Total Rows')).toBeTruthy();
      expect(screen.getByText('Imported')).toBeTruthy();
    });
  });

  it('UserManagementPage hides Reset Password for ADM-ROOT-001 and resets password showing One-Time Credentials Modal', async () => {
    setAuthToken(null);

    const rootAdmin = {
      id: 1,
      numericId: 1,
      userReference: 'ADM-ROOT-001',
      name: 'Super Admin',
      email: 'admin@civnexa.edu',
      role: 'SUPER_ADMIN',
      status: 'ACTIVE',
    };
    const facultyUser = {
      id: 2,
      numericId: 2,
      userReference: 'FAC-2026-001',
      name: 'Prof. Vikram Rao',
      email: 'vikram.rao@civnexa.edu',
      role: 'FACULTY',
      status: 'ACTIVE',
    };
    window.sessionStorage.setItem('civnexa_current_user', JSON.stringify(rootAdmin));
    window.sessionStorage.setItem('civnexa_auth_session', 'active');

    vi.spyOn(adminService, 'getUsers').mockReturnValue([rootAdmin, facultyUser]);
    vi.spyOn(adminService, 'fetchUsers').mockResolvedValue({
      content: [rootAdmin, facultyUser],
      totalElements: 2,
      totalPages: 1,
      page: 0,
      size: 20,
    });
    vi.spyOn(adminService, 'getDepartments').mockResolvedValue([
      { id: 1, code: 'CSE', name: 'Computer Science', status: 'ACTIVE' },
    ]);
    vi.spyOn(adminService, 'getPendingRegistrations').mockResolvedValue([]);
    vi.spyOn(adminService, 'fetchPendingRegistrations').mockResolvedValue([]);
    const resetSpy = vi.spyOn(adminService, 'resetUserPassword').mockResolvedValue({
      ...facultyUser,
      temporaryPassword: 'Civnexa@456789!',
    });

    render(
      <MemoryRouter>
        <AuthProvider>
          <ToastProvider>
            <UserManagementPage />
          </ToastProvider>
        </AuthProvider>
      </MemoryRouter>
    );

    // Only facultyUser should have Reset Password button (hidden for ADM-ROOT-001)
    const resetButtons = await screen.findAllByRole('button', { name: /Reset Password/i });
    expect(resetButtons).toHaveLength(1);
    fireEvent.click(resetButtons[0]);

    expect(await screen.findByText(/Custom Password \(Optional\)/i)).toBeTruthy();
    const submitResetBtn = screen.getByRole('button', { name: /Auto-generate temporary password/i });
    fireEvent.submit(submitResetBtn.closest('form'));

    await waitFor(() => {
      expect(resetSpy).toHaveBeenCalledWith(2, '');
      expect(screen.getByText('Password Reset Successfully')).toBeTruthy();
      expect(screen.getByText('Civnexa@456789!')).toBeTruthy();
    });
  });
});
