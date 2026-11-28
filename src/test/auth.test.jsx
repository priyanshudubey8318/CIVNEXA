import React from 'react';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import LoginPage from '../pages/auth/LoginPage';
import RegisterPage from '../pages/auth/RegisterPage';
import ForgotPasswordPage from '../pages/auth/ForgotPasswordPage';
import AppRoutes from '../routes/AppRoutes';
import authService from '../services/authService';

const renderWithProviders = (ui, initialRoute = '/login') => {
  return render(
    <MemoryRouter initialEntries={[initialRoute]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AuthProvider>
        <ToastProvider>
          {ui}
        </ToastProvider>
      </AuthProvider>
    </MemoryRouter>
  );
};

describe('CIVNEXA Authentication Flows & Component Tests', () => {
  beforeEach(async () => {
    vi.restoreAllMocks();
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  it('renders login page with wordmark, inputs, and institutional onboarding link', async () => {
    renderWithProviders(<LoginPage />, '/login');

    expect(screen.getByText('Sign In to CIVNEXA')).toBeDefined();
    expect(screen.getByLabelText(/Institutional Email Address/i)).toBeDefined();
    expect(screen.getByLabelText(/^Password/i)).toBeDefined();
    expect(screen.getByText(/Institutional Onboarding/i)).toBeDefined();
    expect(screen.queryByText('Select Demo Persona:')).toBeNull();
  });

  it('validates empty and invalid email formats on login', async () => {
    renderWithProviders(<LoginPage />, '/login');

    const emailInput = screen.getByLabelText(/Institutional Email Address/i);
    const passwordInput = screen.getByLabelText(/^Password/i);
    const submitBtn = screen.getByRole('button', { name: /Sign In to Platform/i });

    // Clear email and test empty validation
    fireEvent.change(emailInput, { target: { value: '' } });
    fireEvent.change(passwordInput, { target: { value: '' } });
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Institutional email is required.')).toBeDefined();

    // Invalid format
    fireEvent.change(emailInput, { target: { value: 'not-an-email' } });
    fireEvent.click(submitBtn);

    expect(await screen.findByText(/Please enter a valid email format/i)).toBeDefined();
  });

  it('toggles password visibility between password and text', async () => {
    renderWithProviders(<LoginPage />, '/login');

    const passwordInput = screen.getByLabelText(/^Password/i);
    const toggleBtn = screen.getByLabelText(/Show password/i);

    expect(passwordInput.getAttribute('type')).toBe('password');

    fireEvent.click(toggleBtn);
    expect(passwordInput.getAttribute('type')).toBe('text');

    fireEvent.click(screen.getByLabelText(/Hide password/i));
    expect(passwordInput.getAttribute('type')).toBe('password');
  });

  it('successfully logs in via backend credentials and transitions session', async () => {
    const loginSpy = vi.spyOn(authService, 'login').mockResolvedValueOnce({
      user: {
        id: 'USR-DEAN-001',
        name: 'Prof. Ananya Sen',
        role: 'DEAN',
        roleLabel: 'Dean / Central Admin',
        department: 'Academic Affairs',
        email: 'dean@civnexa.edu',
      },
      token: 'jwt-token-dean-123',
    });

    renderWithProviders(<AppRoutes />, '/login');

    const emailInput = screen.getByLabelText(/Institutional Email Address/i);
    const passwordInput = screen.getByLabelText(/^Password/i);
    const submitBtn = screen.getByRole('button', { name: /Sign In to Platform/i });

    fireEvent.change(emailInput, { target: { value: 'dean@civnexa.edu' } });
    fireEvent.change(passwordInput, { target: { value: 'Password@123' } });
    fireEvent.click(submitBtn);

    expect(loginSpy).toHaveBeenCalledWith({
      email: 'dean@civnexa.edu',
      password: 'Password@123',
    });

    // Wait for redirect to protected overview
    await waitFor(() => {
      expect(screen.getByText('Institutional Conduct & Support Overview')).toBeDefined();
    }, { timeout: 4000 });
  });

  it('renders and processes 2-step DOB and Security Question password recovery', async () => {
    const recoverySpy = vi.spyOn(authService, 'getRecoveryQuestion').mockResolvedValueOnce({
      email: 'student@civnexa.edu',
      securityQuestion: 'What city were you born in?',
    });
    const resetSpy = vi.spyOn(authService, 'resetPassword').mockResolvedValueOnce({
      success: true,
      message: 'Password updated successfully.',
    });

    renderWithProviders(<ForgotPasswordPage />, '/forgot-password');

    expect(screen.getByText('Password Recovery')).toBeDefined();
    fireEvent.change(screen.getByLabelText(/Institutional Email Address/i), {
      target: { value: 'student@civnexa.edu' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Continue to Security Verification/i }));

    expect(await screen.findByText('What city were you born in?')).toBeDefined();
    expect(recoverySpy).toHaveBeenCalledWith('student@civnexa.edu');

    fireEvent.change(screen.getByLabelText(/Date of Birth/i), { target: { value: '2003-05-14' } });
    fireEvent.change(screen.getByLabelText(/Your Security Answer/i), { target: { value: 'Jaipur' } });
    fireEvent.change(screen.getByLabelText(/^New Password/i), { target: { value: 'ValidPass@2026' } });
    fireEvent.change(screen.getByLabelText(/Confirm New Password/i), { target: { value: 'ValidPass@2026' } });
    fireEvent.click(screen.getByRole('button', { name: /Reset Password/i }));

    expect(await screen.findByText('Password Reset Successful')).toBeDefined();
    expect(resetSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        email: 'student@civnexa.edu',
        dateOfBirth: '2003-05-14',
        securityAnswer: 'Jaipur',
        newPassword: 'ValidPass@2026',
      })
    );
  });

  it('validates password matching in ForgotPasswordPage step 2', async () => {
    vi.spyOn(authService, 'getRecoveryQuestion').mockResolvedValueOnce({
      email: 'student@civnexa.edu',
      securityQuestion: 'What was your first pet\'s name?',
    });

    renderWithProviders(<ForgotPasswordPage />, '/forgot-password');
    fireEvent.change(screen.getByLabelText(/Institutional Email Address/i), {
      target: { value: 'student@civnexa.edu' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Continue to Security Verification/i }));

    expect(await screen.findByText(/first pet/i)).toBeDefined();

    fireEvent.change(screen.getByLabelText(/Date of Birth/i), { target: { value: '2003-05-14' } });
    fireEvent.change(screen.getByLabelText(/Your Security Answer/i), { target: { value: 'Bruno' } });
    fireEvent.change(screen.getByLabelText(/^New Password/i), { target: { value: 'ValidPass@2026' } });
    fireEvent.change(screen.getByLabelText(/Confirm New Password/i), { target: { value: 'Mismatch@2026' } });
    fireEvent.click(screen.getByRole('button', { name: /Reset Password/i }));

    expect(await screen.findByText(/do not match/i)).toBeDefined();
  });

  it('submits student registration with DOB and security question and shows Pending Approval confirmation', async () => {
    vi.spyOn(authService, 'getDepartments').mockResolvedValue([
      { id: 1, code: 'CSE', name: 'Computer Science & Engineering' },
    ]);
    const registerSpy = vi.spyOn(authService, 'register').mockResolvedValue({
      id: 42,
      name: 'Neha Verma',
      email: 'neha.verma@civnexa.edu',
      role: 'STUDENT',
      status: 'PENDING_APPROVAL',
    });

    renderWithProviders(<RegisterPage />, '/register');
    expect(await screen.findByRole('option', { name: /Computer Science & Engineering/i })).toBeDefined();

    fireEvent.change(screen.getByLabelText(/First Name/i), { target: { value: 'Neha' } });
    fireEvent.change(screen.getByLabelText(/Last Name/i), { target: { value: 'Verma' } });
    fireEvent.change(screen.getByLabelText(/Official University Email/i), { target: { value: 'neha.verma@civnexa.edu' } });
    fireEvent.change(screen.getByLabelText(/Institutional Roll \/ Registration No\./i), { target: { value: '22CSE099' } });
    fireEvent.change(screen.getByLabelText(/Date of Birth/i), { target: { value: '2003-08-22' } });
    fireEvent.change(screen.getByLabelText(/Security Question/i), {
      target: { value: 'What city were you born in?' },
    });
    fireEvent.change(screen.getByLabelText(/Security Answer/i), { target: { value: 'Jaipur' } });
    fireEvent.change(screen.getByLabelText(/^Password/i), { target: { value: 'StrongPass@2026' } });
    fireEvent.change(screen.getByLabelText(/^Confirm Password/i), { target: { value: 'StrongPass@2026' } });

    fireEvent.click(screen.getByRole('button', { name: /Submit Registration/i }));

    await waitFor(() => {
      expect(registerSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          email: 'neha.verma@civnexa.edu',
          dateOfBirth: '2003-08-22',
          securityQuestion: 'What city were you born in?',
          securityAnswer: 'Jaipur',
        })
      );
    });

    expect((await screen.findAllByText(/pending administrator approval/i)).length).toBeGreaterThan(0);
  });

  it('clears session and returns to public landing page upon logout', async () => {
    const deanUser = {
      id: 'USR-002',
      name: 'Prof. Ananya Sen',
      role: 'DEAN',
      department: 'Academic Affairs',
      email: 'dean@civnexa.edu',
    };

    window.sessionStorage.setItem('civnexa_auth_session', 'active');
    window.sessionStorage.setItem('civnexa_current_user', JSON.stringify(deanUser));

    renderWithProviders(<AppRoutes />, '/dashboard');
    expect(await screen.findByText('Institutional Conduct & Support Overview')).toBeDefined();

    // Click profile dropdown trigger
    const profileBtn = screen.getByRole('button', { name: /Prof. Ananya Sen avatar/i });
    fireEvent.click(profileBtn);

    // Click Sign Out
    const signOutBtn = await screen.findByRole('button', { name: /Sign Out/i });
    fireEvent.click(signOutBtn);

    await waitFor(() => {
      expect(screen.getAllByRole('link', { name: /Sign In/i }).length).toBeGreaterThan(0);
    }, { timeout: 4000 });
  });
});
