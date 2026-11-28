// Institutional Authentication Service for CIVNEXA Frontend
// Integrates with Spring Boot backend API (/api/v1/auth)
// Eliminates simulated demo personas and enforces strict in-memory JWT authentication

import { apiClient, setAuthToken, clearAuthToken } from './apiClient.js';
import { ROLES } from '../constants/roles.js';

/**
 * Normalizes backend UserResponse into frontend user structure
 * Supports both full backend DTOs (with name, userReference, role, passwordChangeRequired)
 * and legacy/mock personas.
 * @param {Object} user - UserResponse from backend
 * @returns {Object|null}
 */
export const mapBackendUserToFrontend = (user) => {
  if (!user || typeof user !== 'object') return null;

  // Derive human-readable full name prioritizing backend user.name,
  // then firstName/lastName combination, then email, and finally fallback
  const nameParts = [user.firstName, user.lastName].filter(Boolean).join(' ');
  const fullName = user.name || (nameParts.length > 0 ? nameParts : '') || user.email || 'Institutional User';

  const roleKey = user.role || 'STUDENT';
  const roleConfig = ROLES[roleKey] || ROLES.STUDENT;

  // Normalize departmental allocation
  const departmentName = user.department || user.departmentName ||
    (roleKey === 'SUPER_ADMIN' ? 'CIVNEXA Platform' : 'General Administration');

  // Derive first and last names if not explicitly separated
  const firstName = user.firstName || (user.name ? user.name.split(' ')[0] : '');
  const lastName = user.lastName || (user.name && user.name.includes(' ') ? user.name.substring(user.name.indexOf(' ') + 1) : '');

  return {
    id: user.id,
    userReference: user.userReference || `USR-${user.id || '001'}`,
    institutionalId: user.institutionalId || user.rollNumber || user.rollNo || '',
    email: user.email || '',
    firstName,
    lastName,
    name: fullName,
    role: roleKey,
    roleLabel: roleConfig.label || roleKey,
    status: user.status || 'ACTIVE',
    department: departmentName,
    departmentName: departmentName,
    departmentCode: user.departmentCode || '',
    title: user.title || roleConfig.label || roleKey,
    rollNo: user.rollNumber || user.rollNo || user.institutionalId || '',
    enrollmentNumber: user.enrollmentNumber || '',
    course: user.course || '',
    semester: user.semester || '',
    section: user.section || '',
    cgpa: user.cgpa,
    phone: user.phone || '',
    dateOfBirth: user.dateOfBirth || null,
    createdAt: user.createdAt,
    lastLoginAt: user.lastLoginAt,
    passwordChangeRequired: Boolean(user.passwordChangeRequired),
    qrToken: user.qrToken || null,
    qrRevoked: Boolean(user.qrRevoked),
    avatar: user.avatar || null,
  };
};

export const authService = {
  /**
   * Real backend authentication via Spring Boot /api/v1/auth/login
   * Unwraps backend ApiResponse envelope { success: true, message: '...', data: { accessToken, user, ... } }
   * @param {Object} credentials - { email, password }
   * @returns {Promise<Object>} { user, token, tokenType, expiresIn }
   */
  login: async ({ email, password }) => {
    if (!email || !email.trim()) {
      throw new Error('Institutional email is required.');
    }

    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailRegex.test(email.trim())) {
      throw new Error('Please enter a valid email format (e.g., name@civnexa.edu).');
    }

    if (!password) {
      throw new Error('Password is required.');
    }

    try {
      const response = await apiClient.post('/auth/login', {
        email: email.trim(),
        password,
      });

      // Handle ApiResponse envelope { success, message, data: { accessToken, tokenType, expiresInMs, user } }
      // as well as direct mock payloads { accessToken, user }
      const payload = response?.data?.data || response?.data || response;
      const token = payload?.accessToken || response?.accessToken || null;
      if (token) {
        setAuthToken(token);
      }

      const rawUser = payload?.user || response?.user || null;
      const mappedUser = mapBackendUserToFrontend(rawUser);

      const tokenType = payload?.tokenType || response?.tokenType || 'Bearer';
      const expiresIn = payload?.expiresInMs || payload?.expiresIn || response?.expiresInMs || response?.expiresIn || 900000;

      return {
        user: mappedUser,
        token: token,
        tokenType: tokenType,
        expiresIn: expiresIn,
      };
    } catch (error) {
      if (error.status === 401) {
        throw new Error('Invalid email or password.');
      } else if (error.status === 429) {
        throw new Error('Too many login attempts. Please wait before trying again.');
      } else if (error.status === 0 || error.code === 'ERR_NETWORK') {
        throw new Error('Unable to connect to CIVNEXA authentication service.');
      }
      throw new Error(error.message || 'Authentication failed. Please verify your credentials.');
    }
  },

  /**
   * Student registration via Spring Boot /api/v1/auth/register
   * Handles 403 Forbidden when self-registration is disabled by institutional policy
   * @param {Object} registrationData
   */
  register: async (registrationData) => {
    try {
      const name = registrationData.name ||
        [registrationData.firstName, registrationData.lastName].filter(Boolean).join(' ').trim();
      const rollNumber = registrationData.rollNumber || registrationData.institutionalId;

      const payload = {
        name,
        firstName: registrationData.firstName,
        lastName: registrationData.lastName,
        email: registrationData.email?.trim(),
        rollNumber: rollNumber?.trim(),
        institutionalId: rollNumber?.trim(),
        departmentId: registrationData.departmentId || null,
        department: registrationData.department || null,
        password: registrationData.password,
        phone: registrationData.phone ? registrationData.phone.trim() : null,
        dateOfBirth: registrationData.dateOfBirth || null,
        securityQuestion: registrationData.securityQuestion || null,
        securityAnswer: registrationData.securityAnswer?.trim() || null,
        role: 'STUDENT',
      };

      const response = await apiClient.post('/auth/register', payload);
      const resPayload = response?.data?.data || response?.data || response;
      const token = resPayload?.accessToken || response?.accessToken || null;
      if (token) {
        setAuthToken(token);
      }
      const rawUser = resPayload?.user || resPayload;
      const mappedUser = mapBackendUserToFrontend(rawUser);
      return {
        user: mappedUser,
        token: token,
        status: rawUser?.status,
        emailDeliveryStatus: rawUser?.emailDeliveryStatus || resPayload?.emailDeliveryStatus || 'DELIVERED',
        emailDeliveryMessage: rawUser?.emailDeliveryMessage || resPayload?.emailDeliveryMessage || '',
        message: response?.message || response?.data?.message || '',
      };
    } catch (error) {
      const fieldErrors = error.data?.data || null;
      let msg = error.message || 'Registration failed. Please contact your administrator.';
      if (error.status === 403) {
        msg = 'Public registration is disabled by institutional policy. Student accounts are provisioned by the university administration.';
      } else if (error.status === 409) {
        if (error.message && error.message.toLowerCase().includes('roll')) {
          msg = 'Roll number is already registered.';
        } else if (error.message && error.message.toLowerCase().includes('email')) {
          msg = 'Email address is already registered.';
        } else {
          msg = 'An account with this institutional email or ID already exists.';
        }
      }
      const err = new Error(msg);
      err.status = error.status;
      err.fieldErrors = fieldErrors;
      err.isPolicyBlocked = error.status === 403;
      throw err;
    }
  },

  /**
   * Changes authenticated user password via /api/v1/auth/change-password
   * @param {Object} param0 - { currentPassword, newPassword, confirmPassword }
   * @returns {Promise<Object>}
   */
  changePassword: async ({ currentPassword, newPassword, confirmPassword }) => {
    try {
      const response = await apiClient.post('/auth/change-password', {
        currentPassword,
        newPassword,
        confirmPassword,
      });
      const payload = response?.data?.data || response?.data || response;
      const rawUser = payload?.user || payload;
      const mappedUser = mapBackendUserToFrontend(rawUser);
      return {
        success: true,
        message: response?.message || 'Password changed successfully.',
        user: mappedUser,
      };
    } catch (error) {
      const fieldErrors = error.data?.data || null;
      const err = new Error(error.message || 'Failed to change password. Please check your inputs.');
      err.status = error.status;
      err.fieldErrors = fieldErrors;
      throw err;
    }
  },

  /**
   * Verify institutional email with 6-digit OTP
   * @param {Object} param0 - { email, otp }
   * @returns {Promise<Object>}
   */
  verifyEmail: async ({ email, otp }) => {
    if (!email || !email.trim()) {
      throw new Error('Institutional email is required.');
    }
    if (!otp || !otp.trim()) {
      throw new Error('Verification code is required.');
    }
    try {
      const response = await apiClient.post('/auth/verify-email', {
        email: email.trim(),
        otp: otp.trim(),
      });
      const payload = response?.data?.data || response?.data || response;
      const rawUser = payload?.user || payload;
      return {
        success: true,
        message: response?.message || 'Email verified successfully.',
        user: mapBackendUserToFrontend(rawUser),
      };
    } catch (error) {
      if (error.status === 400) {
        throw new Error(error.message || 'Invalid or expired verification code.');
      }
      if (error.status === 429) {
        throw new Error('Too many verification attempts. Please wait or request a new code.');
      }
      throw new Error(error.message || 'Verification failed. Please try again.');
    }
  },

  /**
   * Resend 6-digit verification code with 60s cooldown enforcement
   * @param {Object} param0 - { email }
   * @returns {Promise<Object>}
   */
  resendVerification: async ({ email }) => {
    if (!email || !email.trim()) {
      throw new Error('Institutional email is required.');
    }
    try {
      const response = await apiClient.post('/auth/resend-verification', {
        email: email.trim(),
      });
      return {
        success: true,
        message: response.message || 'Fresh verification code dispatched.',
      };
    } catch (error) {
      if (error.status === 429) {
        throw new Error('Please wait at least 60 seconds before requesting another code.');
      }
      throw new Error(error.message || 'Failed to resend verification code.');
    }
  },

  /**
   * Retrieve active academic departments
   * @returns {Promise<Array>}
   */
  getDepartments: async () => {
    try {
      const response = await apiClient.get('/departments');
      const raw = response?.data?.data !== undefined ? response.data.data : (response?.data !== undefined ? response.data : response);
      if (Array.isArray(raw)) {
        return raw;
      }
      return [];
    } catch (error) {
      console.warn('Failed to fetch departments from backend', error);
      try {
        const stored = JSON.parse(localStorage.getItem('civnexa_departments_store') || '[]');
        if (Array.isArray(stored) && stored.length > 0) return stored;
      } catch {}
      return [];
    }
  },

  /**
   * Retrieves authenticated profile for current in-memory JWT via /api/v1/auth/me
   * @returns {Promise<Object|null>}
   */
  getCurrentUser: async () => {
    try {
      const response = await apiClient.get('/auth/me');
      const rawUser = response?.data?.data || response?.data || response;
      return mapBackendUserToFrontend(rawUser);
    } catch (error) {
      clearAuthToken();
      return null;
    }
  },

  /**
   * Terminate active session and clear in-memory JWT token
   */
  logout: async () => {
    try {
      await apiClient.post('/auth/logout');
    } catch (e) {
      // Ignore network errors or unauthenticated errors during logout
    }
    clearAuthToken();
    try {
      if (typeof window !== 'undefined') {
        window.sessionStorage.removeItem('civnexa_auth_session');
        window.sessionStorage.removeItem('civnexa_current_user');
        window.sessionStorage.removeItem('civnexa_auth_token');
        window.sessionStorage.removeItem('civnexa_token');
        window.localStorage.removeItem('civnexa_auth_session');
        window.localStorage.removeItem('civnexa_current_user');
        window.localStorage.removeItem('civnexa_auth_token');
        window.localStorage.removeItem('civnexa_token');
      }
    } catch (e) {
      console.warn('Storage cleanup notice', e);
    }
    return { success: true };
  },

  /**
   * Fetch user's configured security question for DOB + Security Question recovery
   * @param {string} email
   * @returns {Promise<{ email: string, securityQuestion: string }>}
   */
  getRecoveryQuestion: async (email) => {
    if (!email || !email.trim()) {
      throw new Error('Please provide an institutional email address.');
    }
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailRegex.test(email.trim())) {
      throw new Error('Please enter a valid institutional email format.');
    }

    try {
      const response = await apiClient.post('/auth/recovery-question', {
        email: email.trim(),
      });
      const data = response?.data?.data || response?.data || response;
      return {
        email: data?.email || email.trim(),
        securityQuestion: data?.securityQuestion || '',
      };
    } catch (error) {
      throw new Error(error?.response?.data?.message || error.message || 'Unable to retrieve recovery question.');
    }
  },

  /**
   * Initiates password recovery by fetching the security question (OTP-free)
   */
  requestPasswordReset: async (params) => {
    const email = typeof params === 'string' ? params : params?.email;
    return authService.getRecoveryQuestion(email);
  },

  /**
   * Alias for requestPasswordReset
   */
  forgotPassword: async (params) => {
    return authService.requestPasswordReset(params);
  },

  /**
   * Password reset confirmation with Date of Birth + Security Question Answer via /api/v1/auth/reset-password
   * @param {Object} param0 - { email, dateOfBirth, securityAnswer, newPassword, confirmPassword }
   * @returns {Promise<Object>}
   */
  resetPassword: async ({ email, dateOfBirth, securityAnswer, newPassword, confirmPassword } = {}) => {
    if (!email || !email.trim()) {
      throw new Error('Institutional email is required.');
    }
    if (!dateOfBirth) {
      throw new Error('Date of birth is required.');
    }
    if (!securityAnswer || !securityAnswer.trim()) {
      throw new Error('Security answer is required.');
    }
    if (!newPassword || newPassword.length < 8) {
      throw new Error('Password must be at least 8 characters long.');
    }
    if (!/\d/.test(newPassword)) {
      throw new Error('Password must include at least one number.');
    }
    if (!/[A-Z]/.test(newPassword)) {
      throw new Error('Password must include at least one uppercase letter.');
    }
    if (confirmPassword !== undefined && newPassword !== confirmPassword) {
      throw new Error('Passwords do not match.');
    }

    try {
      const response = await apiClient.post('/auth/reset-password', {
        email: email.trim(),
        dateOfBirth,
        securityAnswer: securityAnswer.trim(),
        newPassword,
        confirmPassword: confirmPassword ?? newPassword,
      });
      return {
        success: true,
        message: response?.message || response?.data?.message || 'Password updated successfully. You may now sign in with your new credentials.',
      };
    } catch (error) {
      throw new Error(error?.response?.data?.message || error.message || 'Failed to reset password. Please verify your date of birth and security answer.');
    }
  },
};

export default authService;
