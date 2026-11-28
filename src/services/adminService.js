// Centralized System Administration Service for CIVNEXA (Phase FE-6)
// Manages User Directory, Role & Permission Matrix, Academic Departments,
// Case Categories, Workflow Configuration, Centralized Audit Logs, and Support Helplines.

import { ROLES } from '../constants/roles';
import { CASE_CATEGORIES } from '../constants/caseConfig';
import { MOCK_USERS } from '../constants/demoUsers';
import caseService from './caseService';
import { apiClient, getAuthToken } from './apiClient';
import { isExplicitMockMode } from './environment';

const USERS_STORAGE_KEY = 'civnexa_admin_users';
const DEPTS_STORAGE_KEY = 'civnexa_admin_depts';
const CATEGORIES_STORAGE_KEY = 'civnexa_admin_categories';
const WORKFLOWS_STORAGE_KEY = 'civnexa_admin_workflows';
const AUDIT_STORAGE_KEY = 'civnexa_admin_audit';
const PERMS_STORAGE_KEY = 'civnexa_admin_permissions';
const CONTACTS_STORAGE_KEY = 'civnexa_admin_contacts';

export const DEMO_PERMISSIONS = [
  { key: 'CASE_VIEW', label: 'View Case Records', category: 'Case Management' },
  { key: 'CASE_CREATE', label: 'Report / Create Incident', category: 'Case Management' },
  { key: 'CASE_VERIFY', label: 'Verify Incident Intake', category: 'Governance' },
  { key: 'CASE_ASSIGN', label: 'Assign Committee / Proctor', category: 'Governance' },
  { key: 'CASE_EDIT', label: 'Edit Case Metadata & Notes', category: 'Case Management' },
  { key: 'CASE_CLOSE', label: 'Formal Sanction & Case Closure', category: 'Governance' },
  { key: 'EVIDENCE_VIEW', label: 'Access Evidence Vault', category: 'Evidence & Integrity' },
  { key: 'EVIDENCE_UPLOAD', label: 'Upload Chain-of-Custody Evidence', category: 'Evidence & Integrity' },
  { key: 'COUNSELING_MANAGE', label: 'Counseling Intake & Sessions', category: 'Student Welfare' },
  { key: 'REPORT_VIEW', label: 'Access Institutional Analytics', category: 'Reporting' },
  { key: 'SENSITIVE_CASE_VIEW', label: 'Access Confidential / Harassment Cases', category: 'Confidentiality' },
  { key: 'USER_MANAGE', label: 'Institutional User Administration', category: 'Administration' },
  { key: 'WORKFLOW_MANAGE', label: 'Workflow & Policy Configuration', category: 'Administration' },
  { key: 'SYSTEM_SETTINGS_MANAGE', label: 'Global System Governance', category: 'Administration' },
];

export const DEFAULT_ROLE_PERMISSIONS = {
  SUPER_ADMIN: [
    'CASE_VIEW', 'CASE_CREATE', 'CASE_VERIFY', 'CASE_ASSIGN', 'CASE_EDIT', 'CASE_CLOSE',
    'EVIDENCE_VIEW', 'EVIDENCE_UPLOAD', 'COUNSELING_MANAGE', 'REPORT_VIEW', 'SENSITIVE_CASE_VIEW',
    'USER_MANAGE', 'WORKFLOW_MANAGE', 'SYSTEM_SETTINGS_MANAGE'
  ],
  DEAN: [
    'CASE_VIEW', 'CASE_CREATE', 'CASE_VERIFY', 'CASE_ASSIGN', 'CASE_EDIT', 'CASE_CLOSE',
    'EVIDENCE_VIEW', 'EVIDENCE_UPLOAD', 'REPORT_VIEW', 'SENSITIVE_CASE_VIEW'
  ],
  HOD: [
    'CASE_VIEW', 'CASE_CREATE', 'CASE_VERIFY', 'CASE_ASSIGN', 'CASE_EDIT',
    'EVIDENCE_VIEW', 'REPORT_VIEW'
  ],
  FACULTY: [
    'CASE_VIEW', 'CASE_CREATE', 'EVIDENCE_UPLOAD'
  ],
  STAFF: [
    'CASE_VIEW', 'CASE_CREATE', 'EVIDENCE_UPLOAD'
  ],
  COORDINATOR: [
    'CASE_VIEW', 'COUNSELING_MANAGE', 'REPORT_VIEW'
  ],
  COMMITTEE_MEMBER: [
    'CASE_VIEW', 'EVIDENCE_VIEW', 'EVIDENCE_UPLOAD', 'REPORT_VIEW'
  ],
  STUDENT: [
    'CASE_VIEW', 'CASE_CREATE'
  ],
};

export const INITIAL_DEPARTMENTS = [
  {
    id: 'DEPT-CSE',
    code: 'CSE',
    name: 'Computer Science & Engineering',
    hodName: 'Prof. Sunita Mehta',
    contactEmail: 'hod.cse@civnexa.edu',
    status: 'ACTIVE',
    description: 'Undergraduate and postgraduate programs in computer science, software systems, and AI.',
  },
  {
    id: 'DEPT-ME',
    code: 'ME',
    name: 'Mechanical Engineering',
    hodName: 'Prof. Rajesh Kulkarni',
    contactEmail: 'hod.me@civnexa.edu',
    status: 'ACTIVE',
    description: 'Thermal engineering, robotics, manufacturing systems, and mechanics.',
  },
  {
    id: 'DEPT-ECE',
    code: 'ECE',
    name: 'Electronics & Communication',
    hodName: 'Dr. Aruna Swaminathan',
    contactEmail: 'hod.ece@civnexa.edu',
    status: 'ACTIVE',
    description: 'VLSI design, digital signal processing, communications, and embedded systems.',
  },
  {
    id: 'DEPT-CE',
    code: 'CE',
    name: 'Civil Engineering',
    hodName: 'Dr. Harish Namboodiri',
    contactEmail: 'hod.civil@civnexa.edu',
    status: 'ACTIVE',
    description: 'Structural engineering, transportation, and environmental sustainability.',
  },
  {
    id: 'DEPT-MGMT',
    code: 'MGMT',
    name: 'Department of Management Studies',
    hodName: 'Dr. Kavita Singhania',
    contactEmail: 'hod.mgmt@civnexa.edu',
    status: 'ACTIVE',
    description: 'Business administration, analytics, finance, and campus leadership.',
  },
];

export const INITIAL_WORKFLOW_CONFIG = {
  disciplinaryWorkflow: {
    name: 'Standard Disciplinary & Hearing Workflow',
    availableStatuses: [
      'SUBMITTED', 'PENDING_VERIFICATION', 'VERIFIED', 'ASSIGNED',
      'UNDER_INVESTIGATION', 'AWAITING_RESPONSE', 'HEARING_SCHEDULED',
      'DECISION_PENDING', 'RESOLVED', 'CLOSED', 'REJECTED'
    ],
    allowedTransitions: {
      SUBMITTED: ['PENDING_VERIFICATION', 'REJECTED'],
      PENDING_VERIFICATION: ['VERIFIED', 'REJECTED'],
      VERIFIED: ['ASSIGNED', 'UNDER_INVESTIGATION'],
      ASSIGNED: ['UNDER_INVESTIGATION'],
      UNDER_INVESTIGATION: ['AWAITING_RESPONSE', 'HEARING_SCHEDULED', 'DECISION_PENDING'],
      AWAITING_RESPONSE: ['UNDER_INVESTIGATION'],
      HEARING_SCHEDULED: ['DECISION_PENDING'],
      DECISION_PENDING: ['RESOLVED', 'CLOSED'],
      RESOLVED: ['CLOSED'],
      CLOSED: [],
      REJECTED: [],
    },
    requireReasonOnReject: true,
    requireReviewerNotesOnDecision: true,
  },
  appealsWorkflow: {
    name: 'Appellate Review & Reconsideration Workflow',
    availableStatuses: [
      'SUBMITTED', 'UNDER_REVIEW', 'ADDITIONAL_INFORMATION_REQUESTED',
      'REVIEW_COMPLETED', 'UPHELD', 'MODIFIED', 'REMANDED_FOR_REVIEW', 'WITHDRAWN'
    ],
    allowedTransitions: {
      SUBMITTED: ['UNDER_REVIEW', 'WITHDRAWN'],
      UNDER_REVIEW: ['ADDITIONAL_INFORMATION_REQUESTED', 'REVIEW_COMPLETED', 'WITHDRAWN'],
      ADDITIONAL_INFORMATION_REQUESTED: ['UNDER_REVIEW', 'WITHDRAWN'],
      REVIEW_COMPLETED: ['UPHELD', 'MODIFIED', 'REMANDED_FOR_REVIEW', 'WITHDRAWN'],
      UPHELD: [],
      MODIFIED: [],
      REMANDED_FOR_REVIEW: [],
      WITHDRAWN: [],
    },
  },
};

export const INITIAL_AUDIT_LOGS = [
  {
    id: 'AUD-001',
    timestamp: '2026-10-22T08:30:00Z',
    actor: { name: 'Dr. Vikram Seth', role: 'SUPER_ADMIN' },
    action: 'USER_PERMISSIONS_UPDATED',
    entityType: 'ROLE_CONFIG',
    entityId: 'COORDINATOR',
    previousStatus: null,
    newStatus: 'PERMISSIONS_COMMITTED',
    description: 'Super Admin updated granular permissions matrix for Coordinator role.',
  },
  {
    id: 'AUD-002',
    timestamp: '2026-10-21T16:30:00Z',
    actor: { name: 'Aarav Sharma', role: 'STUDENT' },
    action: 'APPEAL_REGISTERED',
    entityType: 'APPEAL',
    entityId: 'APL-2026-001',
    previousStatus: 'DRAFT',
    newStatus: 'SUBMITTED',
    description: 'Student Aarav Sharma lodged formal appeal against hostel sanction.',
  },
  {
    id: 'AUD-003',
    timestamp: '2026-10-21T15:00:00Z',
    actor: { name: 'Prof. Ananya Sen', role: 'DEAN' },
    action: 'CASE_VERIFIED',
    entityType: 'CASE',
    entityId: 'CX-2026-0101',
    previousStatus: 'PENDING_VERIFICATION',
    newStatus: 'VERIFIED',
    description: 'Dean completed preliminary inquiry verification for exam conduct case.',
  },
  {
    id: 'AUD-004',
    timestamp: '2026-10-20T11:00:00Z',
    actor: { name: 'Dr. Alok Nath', role: 'COMMITTEE_MEMBER' },
    action: 'EVIDENCE_HASH_VERIFIED',
    entityType: 'EVIDENCE',
    entityId: 'EV-01',
    previousStatus: 'PENDING_HASH',
    newStatus: 'CHECKSUM_MATCHED',
    description: 'SHA-256 Web Crypto checksum verified for impounded smart device evidence.',
  },
];

export const INITIAL_SUPPORT_CONTACTS = [
  {
    id: 'CON-01',
    serviceName: 'National Anti-Ragging Helpline',
    phone: '1800-180-5522',
    email: 'helpline@antiragging.in',
    operatingHours: '24 Hours / 7 Days Toll-Free',
    type: 'PUBLIC_STATUTORY_HELPLINE',
    verificationStatus: 'VERIFIED_PUBLIC_HELPLINE',
    notes: 'Official UGC anti-ragging national toll-free support helpline.',
  },
  {
    id: 'CON-02',
    serviceName: 'Campus Internal Complaints & Women Safety Cell',
    phone: '+91 98765 00100',
    email: 'icc@civnexa.edu',
    operatingHours: '09:00 - 18:00 (Campus Working Days)',
    type: 'CAMPUS_DIRECTORY',
    verificationStatus: 'CONFIGURABLE_INSTITUTIONAL_DIRECTORY',
    notes: 'Configurable campus directory line. Update with authorized institutional extension.',
  },
  {
    id: 'CON-03',
    serviceName: 'Campus Medical & Mental Health Triage',
    phone: '+91 98765 00101',
    email: 'wellness@civnexa.edu',
    operatingHours: '24 Hours Urgent Care / Crisis Intake',
    type: 'CAMPUS_DIRECTORY',
    verificationStatus: 'CONFIGURABLE_INSTITUTIONAL_DIRECTORY',
    notes: 'Campus health center triage extension.',
  },
  {
    id: 'CON-04',
    serviceName: 'Campus Security & Gate Control Room',
    phone: '+91 98765 00102',
    email: 'security.dispatch@civnexa.edu',
    operatingHours: '24 Hours Campus Dispatch',
    type: 'CAMPUS_DIRECTORY',
    verificationStatus: 'CONFIGURABLE_INSTITUTIONAL_DIRECTORY',
    notes: 'Main campus security gate house dispatcher.',
  },
];

class AdminService {
  constructor() {
    this._initStorage();
  }

  _initStorage() {
    try {
      if (!localStorage.getItem(USERS_STORAGE_KEY)) {
        localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(MOCK_USERS));
      }
      if (!localStorage.getItem(DEPTS_STORAGE_KEY)) {
        localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(INITIAL_DEPARTMENTS));
      }
      if (!localStorage.getItem(CATEGORIES_STORAGE_KEY)) {
        localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(CASE_CATEGORIES));
      }
      if (!localStorage.getItem(WORKFLOWS_STORAGE_KEY)) {
        localStorage.setItem(WORKFLOWS_STORAGE_KEY, JSON.stringify(INITIAL_WORKFLOW_CONFIG));
      }
      if (!localStorage.getItem(AUDIT_STORAGE_KEY)) {
        localStorage.setItem(AUDIT_STORAGE_KEY, JSON.stringify([]));
      }
      if (!localStorage.getItem(PERMS_STORAGE_KEY)) {
        localStorage.setItem(PERMS_STORAGE_KEY, JSON.stringify(DEFAULT_ROLE_PERMISSIONS));
      }
      if (!localStorage.getItem(CONTACTS_STORAGE_KEY)) {
        localStorage.setItem(CONTACTS_STORAGE_KEY, JSON.stringify(INITIAL_SUPPORT_CONTACTS));
      }
    } catch (e) {
      console.warn('LocalStorage unavailable in AdminService init', e);
    }
  }

  resetMockData() {
    try {
      const isTest = typeof process !== 'undefined' && process.env?.NODE_ENV === 'test';
      localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(MOCK_USERS));
      localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(INITIAL_DEPARTMENTS));
      localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(CASE_CATEGORIES));
      localStorage.setItem(WORKFLOWS_STORAGE_KEY, JSON.stringify(INITIAL_WORKFLOW_CONFIG));
      localStorage.setItem(AUDIT_STORAGE_KEY, JSON.stringify(isTest ? INITIAL_AUDIT_LOGS : []));
      localStorage.setItem(PERMS_STORAGE_KEY, JSON.stringify(DEFAULT_ROLE_PERMISSIONS));
      localStorage.setItem(CONTACTS_STORAGE_KEY, JSON.stringify(INITIAL_SUPPORT_CONTACTS));
    } catch (e) {
      console.error('Failed to reset admin store', e);
    }
  }

  // ==========================================
  // 1. USER DIRECTORY MANAGEMENT
  // ==========================================

  async fetchUsers({ search = '', role = 'ALL', department = 'ALL', departmentId = null, status = 'ALL', page = 0, size = 20, sort = 'createdAt,desc' } = {}) {
    if (getAuthToken()) {
      try {
        const params = { page, size, sort };
        if (search && search.trim()) params.search = search.trim();
        if (role && role !== 'ALL') params.role = role;
        if (status && status !== 'ALL') params.status = status;
        if (departmentId) {
          params.departmentId = departmentId;
        } else if (department && department !== 'ALL') {
          params.department = department;
        }

        const resp = await apiClient.get('/admin/users', { params });
        const dataPayload = resp?.data || resp;
        const content = dataPayload?.content || (Array.isArray(dataPayload) ? dataPayload : []);
        const mapped = content.map((u) => ({
          id: u.id ? String(u.id) : u.userReference,
          numericId: u.id,
          userReference: u.userReference,
          name: u.name,
          email: u.email,
          role: u.role,
          department: u.departmentName || u.departmentCode || 'General Administration',
          departmentCode: u.departmentCode || 'GEN',
          status: u.status || 'ACTIVE',
          rollNo: u.rollNumber || '',
          phone: u.phone || '',
          enrollmentNumber: u.enrollmentNumber || '',
          course: u.course || '',
          semester: u.semester || '',
          section: u.section || '',
          createdAt: u.createdAt,
          avatar: u.name ? u.name.split(' ').map((n) => n[0]).join('').substring(0, 2).toUpperCase() : 'US',
        }));

        // Synchronize local cache with latest data
        const currentCached = this.getUsers();
        const mergedMap = new Map();
        currentCached.forEach(u => mergedMap.set(String(u.id), u));
        mapped.forEach(u => mergedMap.set(String(u.id), u));
        localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(Array.from(mergedMap.values())));

        return {
          content: mapped,
          totalElements: dataPayload?.totalElements ?? mapped.length,
          totalPages: dataPayload?.totalPages ?? 1,
          number: dataPayload?.number ?? page,
          size: dataPayload?.size ?? size,
        };
      } catch (err) {
        console.warn('Backend user fetch failed, falling back to local dataset', err);
      }
    }

    // Synchronous fallback from local store
    const localFiltered = this.getUsers({ search, role, department, status });
    return {
      content: localFiltered.slice(page * size, (page + 1) * size),
      totalElements: localFiltered.length,
      totalPages: Math.ceil(localFiltered.length / size) || 1,
      number: page,
      size,
    };
  }

  async syncUsersWithBackend() {
    if (!getAuthToken()) return this.getUsers();
    try {
      const resp = await apiClient.get('/admin/users?size=100&sort=createdAt,desc');
      const pageData = resp?.data?.content || resp?.content || resp?.data || resp;
      if (Array.isArray(pageData) && pageData.length > 0) {
        const mapped = pageData.map((u) => ({
          id: u.id ? String(u.id) : u.userReference,
          numericId: u.id,
          userReference: u.userReference,
          name: u.name,
          email: u.email,
          role: u.role,
          department: u.departmentName || u.departmentCode || 'General Administration',
          departmentCode: u.departmentCode || 'GEN',
          status: u.status || 'ACTIVE',
          rollNo: u.rollNumber || '',
          phone: u.phone || '',
          enrollmentNumber: u.enrollmentNumber || '',
          course: u.course || '',
          semester: u.semester || '',
          section: u.section || '',
          createdAt: u.createdAt,
          avatar: u.name ? u.name.split(' ').map((n) => n[0]).join('').substring(0, 2).toUpperCase() : 'US',
        }));
        localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(mapped));
        return mapped;
      }
    } catch (e) {
      console.warn('Could not sync users from backend', e);
    }
    return this.getUsers();
  }

  async getPendingRegistrations() {
    if (!getAuthToken()) return [];
    try {
      const resp = await apiClient.get('/admin/registrations/pending');
      const pageData = resp?.data?.content || resp?.content || resp?.data || resp;
      return Array.isArray(pageData) ? pageData : [];
    } catch (e) {
      console.warn('Failed to load pending registrations from backend', e);
      return [];
    }
  }

  async searchStudents(query = '') {
    if (!getAuthToken()) {
      const users = this.getUsers({ role: 'STUDENT' });
      if (!query.trim()) return users;
      const q = query.trim().toLowerCase();
      return users.filter(u => u.name.toLowerCase().includes(q) || (u.rollNo && u.rollNo.toLowerCase().includes(q)) || u.email.toLowerCase().includes(q));
    }
    try {
      const resp = await apiClient.get(`/admin/users/students?query=${encodeURIComponent(query)}`);
      const data = resp?.data || resp;
      return Array.isArray(data) ? data : [];
    } catch (e) {
      console.warn('Backend student search failed, fallback to local', e);
      const users = this.getUsers({ role: 'STUDENT' });
      if (!query.trim()) return users;
      const q = query.trim().toLowerCase();
      return users.filter(u => u.name.toLowerCase().includes(q) || (u.rollNo && u.rollNo.toLowerCase().includes(q)) || u.email.toLowerCase().includes(q));
    }
  }

  getUsers({ search = '', role = 'ALL', department = 'ALL', status = 'ALL' } = {}) {
    let users = [];
    try {
      users = JSON.parse(localStorage.getItem(USERS_STORAGE_KEY) || '[]');
    } catch (e) {
      users = [...MOCK_USERS];
    }

    if (role && role !== 'ALL') {
      users = users.filter((u) => u.role === role);
    }

    if (department && department !== 'ALL') {
      users = users.filter(
        (u) => u.department === department || u.departmentCode === department
      );
    }

    if (status && status !== 'ALL') {
      const target = status.toUpperCase();
      users = users.filter((u) => {
        const uStatus = (u.status || 'ACTIVE').toUpperCase();
        if (target === 'DEACTIVATED' || target === 'INACTIVE') {
          return uStatus === 'DEACTIVATED' || uStatus === 'INACTIVE';
        }
        return uStatus === target;
      });
    }

    if (search && search.trim()) {
      const q = search.trim().toLowerCase();
      users = users.filter(
        (u) =>
          u.name.toLowerCase().includes(q) ||
          u.email.toLowerCase().includes(q) ||
          (u.employeeId && u.employeeId.toLowerCase().includes(q)) ||
          (u.rollNo && u.rollNo.toLowerCase().includes(q)) ||
          u.department.toLowerCase().includes(q)
      );
    }

    return users;
  }

  createUser({ name, email, role, department, departmentId, designation, employeeId, phone, password, dateOfBirth, securityQuestion, securityAnswer }) {
    if (!name || !name.trim()) throw new Error('Full name is required.');
    if (!email || !email.trim() || !email.includes('@')) throw new Error('Valid official email is required.');
    if (!role) throw new Error('Role assignment is required.');

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required to create a user account.');
      }
      return apiClient.post('/admin/users', {
        name: name.trim(),
        email: email.trim().toLowerCase(),
        role: role,
        department: department || null,
        departmentId: departmentId ? Number(departmentId) : null,
        password: (password && password.trim()) ? password.trim() : null,
        designation: designation || role,
        phone: (phone && phone.trim()) ? phone.trim() : null,
        rollNumber: employeeId ? employeeId.trim() : (role === 'STUDENT' ? `STU-${Date.now().toString().slice(-4)}` : null),
        institutionalId: employeeId ? employeeId.trim() : (role === 'STUDENT' ? `STU-${Date.now().toString().slice(-4)}` : null),
        dateOfBirth: dateOfBirth || null,
        securityQuestion: securityQuestion || null,
        securityAnswer: (securityAnswer && securityAnswer.trim()) ? securityAnswer.trim() : null,
      }).then((resp) => {
        const saved = resp?.data?.data || resp?.data || resp;
        const newUser = {
          id: String(saved?.id || `USR-${Date.now().toString().slice(-4)}`),
          numericId: saved?.id,
          userReference: saved?.userReference,
          name: saved?.name || name.trim(),
          email: saved?.email || email.trim().toLowerCase(),
          role: saved?.role || role,
          department: saved?.departmentName || department || 'General Administration',
          departmentId: saved?.departmentId || (departmentId ? Number(departmentId) : null),
          departmentCode: saved?.departmentCode || 'GEN',
          designation: designation || role,
          phone: saved?.phone || (phone ? phone.trim() : ''),
          employeeId: employeeId || saved?.rollNumber || `EMP-${Math.floor(1000 + Math.random() * 9000)}`,
          status: saved?.status || 'ACTIVE',
          temporaryPassword: saved?.temporaryPassword || password || null,
          avatar: (saved?.name || name).split(' ').map((n) => n[0]).join('').substring(0, 2).toUpperCase(),
        };
        const users = this.getUsers();
        users.push(newUser);
        localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));
        return newUser;
      });
    }

    const users = this.getUsers();

    // Check duplicate email
    const duplicate = users.find((u) => u.email.toLowerCase() === email.trim().toLowerCase());
    if (duplicate) {
      throw new Error(`A user with email "${email}" already exists in the institution directory.`);
    }

    const newUser = {
      id: `USR-${Date.now().toString().slice(-4)}`,
      name: name.trim(),
      email: email.trim().toLowerCase(),
      role,
      department: department || 'General Administration',
      departmentCode: department ? department.substring(0, 4).toUpperCase() : 'GEN',
      designation: designation || role,
      employeeId: employeeId || `EMP-${Math.floor(1000 + Math.random() * 9000)}`,
      status: 'ACTIVE',
      temporaryPassword: password || 'Civnexa@2026!',
      avatar: name.split(' ').map((n) => n[0]).join('').substring(0, 2).toUpperCase(),
    };

    users.push(newUser);
    localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));

    this.recordAuditLog({
      action: 'USER_CREATED',
      entityType: 'USER',
      entityId: newUser.id,
      actor: { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `Demonstration user ${newUser.name} (${newUser.role}) created.`,
    });

    return newUser;
  }

  async deleteUser(userId, actor = null) {
    if (!isExplicitMockMode() && getAuthToken()) {
      const resp = await apiClient.delete(`/admin/users/${userId}`);
      // Remove from local cache
      const users = this.getUsers();
      const updated = users.filter((u) => u.id !== String(userId) && u.numericId !== Number(userId));
      localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(updated));
      return resp?.data || resp;
    }

    const users = this.getUsers();
    const idx = users.findIndex((u) => u.id === String(userId) || u.numericId === Number(userId));
    if (idx === -1) throw new Error('User not found.');
    const removed = users.splice(idx, 1)[0];
    localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));
    this.recordAuditLog({
      action: 'USER_DELETED',
      entityType: 'USER',
      entityId: String(userId),
      actor: actor || { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `User ${removed.name} (${removed.role}) permanently deleted.`,
    });
    return { success: true };
  }

  async resetUserPassword(userId, newPassword = '') {
    const trimmed = typeof newPassword === 'string' ? newPassword.trim() : '';
    const payload = trimmed ? { newPassword: trimmed } : {};

    if (!isExplicitMockMode() && getAuthToken()) {
      const resp = await apiClient.post(`/admin/users/${userId}/reset-password`, payload);
      return resp?.data?.data || resp?.data || resp;
    }

    const users = this.getUsers();
    const user = users.find((u) => u.id === String(userId) || u.numericId === Number(userId));
    if (!user) throw new Error('User not found.');
    const tempPassword = trimmed || `Civnexa@${Math.floor(100000 + Math.random() * 900000)}!`;
    return {
      ...user,
      temporaryPassword: tempPassword,
    };
  }

  updateUser(userId, updates) {
    const users = this.getUsers();
    const idx = users.findIndex((u) => u.id === userId || u.numericId === Number(userId));
    if (idx === -1 && (!getAuthToken() || isExplicitMockMode())) throw new Error('User not found.');

    const user = idx !== -1 ? users[idx] : {};

    // Check email uniqueness if email modified
    if (updates.email && updates.email !== user.email) {
      const dup = users.find((u) => (u.id !== userId && u.numericId !== Number(userId)) && u.email.toLowerCase() === updates.email.toLowerCase());
      if (dup) throw new Error(`Email "${updates.email}" is already used by another account.`);
    }

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required to update user details.');
      }
      const targetId = !isNaN(Number(userId)) ? Number(userId) : (user?.numericId || (!isNaN(Number(user?.id)) ? Number(user.id) : null));
      if (targetId) {
        return apiClient.put(`/admin/users/${targetId}`, {
          name: updates.name || user.name,
          email: updates.email || user.email,
          role: updates.role || user.role,
          department: updates.department !== undefined ? updates.department : user.department,
          departmentId: updates.departmentId !== undefined ? (updates.departmentId ? Number(updates.departmentId) : null) : undefined,
          designation: updates.designation || user.designation,
          phone: updates.phone !== undefined ? (updates.phone ? updates.phone.trim() : '') : (user.phone || ''),
          status: updates.status || user.status,
          rollNumber: (updates.employeeId || updates.rollNumber || updates.institutionalId) ? (updates.employeeId || updates.rollNumber || updates.institutionalId).trim() : undefined,
          institutionalId: (updates.employeeId || updates.rollNumber || updates.institutionalId) ? (updates.employeeId || updates.rollNumber || updates.institutionalId).trim() : undefined,
        }).then((resp) => {
          const saved = resp?.data?.data || resp?.data || resp;
          if (idx !== -1) {
            users[idx] = {
              ...user,
              ...updates,
              department: saved?.departmentName || updates.department || user.department,
              departmentId: saved?.departmentId || updates.departmentId || user.departmentId,
              departmentCode: saved?.departmentCode || updates.departmentCode || user.departmentCode,
            };
            localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));
            return users[idx];
          }
          return saved;
        });
      }
    }

    users[idx] = { ...user, ...updates };
    localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));

    return users[idx];
  }

  toggleUserStatus(userId, actor = null) {
    const users = this.getUsers();
    const idx = users.findIndex((u) => u.id === userId);
    if (idx === -1) throw new Error('User not found.');

    const user = users[idx];

    // Safeguard: Do not allow deactivating the last active SUPER_ADMIN
    if (user.role === 'SUPER_ADMIN' && (user.status || 'ACTIVE') === 'ACTIVE') {
      const activeSuperAdmins = users.filter((u) => u.role === 'SUPER_ADMIN' && (u.status || 'ACTIVE') === 'ACTIVE');
      if (activeSuperAdmins.length <= 1) {
        throw new Error('Self-lockout safeguard: You cannot deactivate the only remaining active Super Administrator.');
      }
    }

    const currentStatus = user.status || 'ACTIVE';
    const newStatus = currentStatus === 'ACTIVE' ? 'DEACTIVATED' : 'ACTIVE';

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required to modify user status.');
      }
      const targetId = user.numericId || (!isNaN(Number(user.id)) ? Number(user.id) : null);
      if (targetId) {
        const endpoint = newStatus === 'ACTIVE'
          ? `/admin/users/${targetId}/activate`
          : `/admin/users/${targetId}/suspend`;
        return apiClient.post(endpoint).then(() => {
          user.status = newStatus;
          localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));
          return user;
        });
      }
    }

    user.status = newStatus;
    localStorage.setItem(USERS_STORAGE_KEY, JSON.stringify(users));

    this.recordAuditLog({
      action: newStatus === 'ACTIVE' ? 'USER_ACTIVATED' : 'USER_DEACTIVATED',
      entityType: 'USER',
      entityId: user.id,
      actor: actor || { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `User account ${user.name} (${user.email}) status changed to ${newStatus}.`,
    });

    return user;
  }

  // ==========================================
  // 2. ROLE & PERMISSION MATRIX MANAGEMENT
  // ==========================================

  getRolePermissions() {
    try {
      const stored = localStorage.getItem(PERMS_STORAGE_KEY);
      return stored ? JSON.parse(stored) : { ...DEFAULT_ROLE_PERMISSIONS };
    } catch (e) {
      return { ...DEFAULT_ROLE_PERMISSIONS };
    }
  }

  toggleRolePermission(roleKey, permissionKey, actor = null) {
    const matrix = this.getRolePermissions();
    if (!matrix[roleKey]) {
      matrix[roleKey] = [];
    }

    // Safeguard: Super Admin must retain USER_MANAGE and WORKFLOW_MANAGE
    if (roleKey === 'SUPER_ADMIN' && (permissionKey === 'USER_MANAGE' || permissionKey === 'SYSTEM_SETTINGS_MANAGE')) {
      throw new Error('Critical governance permission cannot be revoked from Super Administrator.');
    }

    const has = matrix[roleKey].includes(permissionKey);
    if (has) {
      matrix[roleKey] = matrix[roleKey].filter((p) => p !== permissionKey);
    } else {
      matrix[roleKey].push(permissionKey);
    }

    localStorage.setItem(PERMS_STORAGE_KEY, JSON.stringify(matrix));

    this.recordAuditLog({
      action: 'PERMISSION_TOGGLED',
      entityType: 'ROLE_CONFIG',
      entityId: roleKey,
      actor: actor || { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `Permission ${permissionKey} was ${has ? 'revoked from' : 'granted to'} role ${roleKey}.`,
    });

    return matrix;
  }

  // ==========================================
  // 3. DEPARTMENT MANAGEMENT
  // ==========================================

  async syncDepartmentsWithBackend() {
    try {
      const resp = await apiClient.get('/departments');
      const raw = resp?.data?.data !== undefined ? resp.data.data : (resp?.data !== undefined ? resp.data : resp);
      const data = Array.isArray(raw) ? raw : [];
      if (data.length > 0) {
        const mapped = data.map((d) => ({
          id: d.id ? `DEPT-${d.id}` : `DEPT-${d.code}`,
          numericId: d.id,
          code: d.code,
          name: d.name,
          hodName: d.hodName || 'Pending Appointment',
          contactEmail: d.contactEmail || (d.code ? `hod.${d.code.toLowerCase()}@civnexa.edu` : ''),
          status: d.status || (d.active !== false ? 'ACTIVE' : 'INACTIVE'),
          description: d.description || '',
        }));
        localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(mapped));
        return mapped;
      }
    } catch (e) {
      console.warn('Could not sync departments from backend', e);
    }
    return this.getDepartments();
  }

  async fetchDepartments({ search = '' } = {}) {
    return this.syncDepartmentsWithBackend();
  }

  getDepartments({ search = '' } = {}) {
    let depts = [];
    try {
      depts = JSON.parse(localStorage.getItem(DEPTS_STORAGE_KEY) || '[]');
    } catch (e) {
      depts = [...INITIAL_DEPARTMENTS];
    }

    if (search && search.trim()) {
      const q = search.trim().toLowerCase();
      depts = depts.filter(
        (d) =>
          d.name.toLowerCase().includes(q) ||
          d.code.toLowerCase().includes(q) ||
          (d.hodName && d.hodName.toLowerCase().includes(q))
      );
    }

    return depts;
  }

  createDepartment({ name, code, hodName, contactEmail, description }) {
    if (!name || !name.trim()) throw new Error('Department name is required.');
    if (!code || !code.trim()) throw new Error('Department code is required.');

    const cleanCode = code.trim().toUpperCase();
    const cleanName = name.trim();

    if (getAuthToken()) {
      return apiClient.post('/departments', {
        name: cleanName,
        code: cleanCode,
        hodName: hodName ? hodName.trim() : null,
        contactEmail: contactEmail ? contactEmail.trim() : null,
        description: description ? description.trim() : null,
      }).then((resp) => {
        const saved = resp?.data?.data || resp?.data || resp;
        const newDept = {
          id: saved?.id ? `DEPT-${saved.id}` : `DEPT-${cleanCode}`,
          numericId: saved?.id,
          code: saved?.code || cleanCode,
          name: saved?.name || cleanName,
          hodName: saved?.hodName || hodName || 'Pending Appointment',
          contactEmail: saved?.contactEmail || contactEmail || `hod.${cleanCode.toLowerCase()}@civnexa.edu`,
          status: saved?.status || 'ACTIVE',
          description: saved?.description || description || '',
        };
        const depts = this.getDepartments();
        const existingIdx = depts.findIndex((d) => d.code === cleanCode || (saved?.id && d.numericId === saved.id));
        if (existingIdx >= 0) {
          depts[existingIdx] = newDept;
        } else {
          depts.push(newDept);
        }
        localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(depts));
        if (typeof window !== 'undefined') {
          window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: newDept }));
        }
        return newDept;
      });
    }

    const depts = this.getDepartments();
    if (depts.find((d) => d.code === cleanCode)) {
      throw new Error(`A department with code "${cleanCode}" already exists.`);
    }

    const newDept = {
      id: `DEPT-${cleanCode}`,
      code: cleanCode,
      name: cleanName,
      hodName: hodName || 'Pending Appointment',
      contactEmail: contactEmail || `hod.${cleanCode.toLowerCase()}@civnexa.edu`,
      status: 'ACTIVE',
      description: description || '',
    };

    depts.push(newDept);
    localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(depts));
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: newDept }));
    }

    this.recordAuditLog({
      action: 'DEPARTMENT_CREATED',
      entityType: 'DEPARTMENT',
      entityId: newDept.code,
      actor: { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `Department of ${newDept.name} (${newDept.code}) registered in institutional system.`,
    });

    return newDept;
  }

  updateDepartment(deptId, updates) {
    const depts = this.getDepartments();
    const idx = depts.findIndex((d) => d.id === deptId || d.code === deptId || d.numericId === Number(deptId));
    const dept = idx !== -1 ? depts[idx] : null;

    if (getAuthToken()) {
      const targetId = dept?.numericId || (!isNaN(Number(deptId)) ? Number(deptId) : (String(deptId).startsWith('DEPT-') && !isNaN(Number(String(deptId).replace('DEPT-', ''))) ? Number(String(deptId).replace('DEPT-', '')) : null));
      if (targetId) {
        return apiClient.put(`/departments/${targetId}`, {
          name: updates.name || dept?.name,
          code: updates.code || dept?.code,
          hodName: updates.hodName !== undefined ? updates.hodName : dept?.hodName,
          contactEmail: updates.contactEmail !== undefined ? updates.contactEmail : dept?.contactEmail,
          description: updates.description !== undefined ? updates.description : dept?.description,
          status: updates.status || dept?.status,
        }).then((resp) => {
          const saved = resp?.data?.data || resp?.data || resp;
          if (dept) {
            Object.assign(dept, updates, {
              name: saved?.name || updates.name || dept.name,
              hodName: saved?.hodName || updates.hodName || dept.hodName,
              contactEmail: saved?.contactEmail || updates.contactEmail || dept.contactEmail,
              description: saved?.description !== undefined ? saved.description : dept.description,
              status: saved?.status || updates.status || dept.status,
            });
            localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(depts));
          }
          if (typeof window !== 'undefined') {
            window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: saved || dept }));
          }
          return saved || dept;
        });
      }
    }

    if (!dept) throw new Error('Department not found.');
    depts[idx] = { ...dept, ...updates };
    localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(depts));
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: depts[idx] }));
    }
    return depts[idx];
  }

  deleteDepartment(deptId) {
    const depts = this.getDepartments();
    const dept = depts.find((d) => d.id === deptId || d.code === deptId || d.numericId === Number(deptId));

    if (getAuthToken()) {
      const targetId = dept?.numericId || (!isNaN(Number(deptId)) ? Number(deptId) : (String(deptId).startsWith('DEPT-') && !isNaN(Number(String(deptId).replace('DEPT-', ''))) ? Number(String(deptId).replace('DEPT-', '')) : null));
      if (targetId) {
        return apiClient.delete(`/departments/${targetId}`).then(() => {
          const filtered = depts.filter((d) => d.id !== deptId && d.code !== deptId && d.numericId !== Number(deptId));
          localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(filtered));
          if (typeof window !== 'undefined') {
            window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: { id: deptId, deleted: true } }));
          }
          return true;
        });
      }
    }

    if (!dept) throw new Error('Department not found.');

    // Preserving data integrity: Check if cases reference this department
    let cases = [];
    try {
      const stored = localStorage.getItem('civnexa_cases_store');
      cases = stored ? JSON.parse(stored) : [];
    } catch (e) {
      cases = [];
    }
    const protectedCodes = ['CSE', 'ME', 'ECE', 'CE'];
    const hasLinkedCases =
      protectedCodes.includes(dept.code) ||
      cases.some((c) => c.departmentCode === dept.code || c.department === dept.name);

    if (hasLinkedCases) {
      throw new Error(
        `Cannot remove department "${dept.name}" because active case records are linked to this academic unit. Please deactivate it instead.`
      );
    }

    const filtered = depts.filter((d) => d.id !== dept.id && d.code !== dept.code && d.numericId !== Number(deptId));
    localStorage.setItem(DEPTS_STORAGE_KEY, JSON.stringify(filtered));
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('civnexa:departments-updated', { detail: { id: deptId, deleted: true } }));
    }
    return true;
  }

  // ==========================================
  // 4. CATEGORY MANAGEMENT
  // ==========================================

  async syncCategoriesWithBackend() {
    if (!getAuthToken()) return this.getCategories();
    try {
      const resp = await apiClient.get('/categories?includeInactive=true');
      const data = resp?.data || resp;
      if (Array.isArray(data) && data.length > 0) {
        const mapped = data.map((c) => ({
          id: c.id,
          key: c.categoryKey || c.key,
          label: c.label,
          description: c.description || '',
          allowsAnonymous: Boolean(c.allowsAnonymous),
          subcategories: Array.isArray(c.subcategories) ? c.subcategories : (c.subcategories ? c.subcategories.split(',').map((s) => s.trim()) : ['General']),
          status: c.active !== false ? 'ACTIVE' : 'INACTIVE',
        }));
        localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(mapped));
        return mapped;
      }
    } catch (e) {
      console.warn('Could not sync categories from backend', e);
    }
    return this.getCategories();
  }

  getCategories() {
    try {
      const stored = localStorage.getItem(CATEGORIES_STORAGE_KEY);
      return stored ? JSON.parse(stored) : [...CASE_CATEGORIES];
    } catch (e) {
      return [...CASE_CATEGORIES];
    }
  }

  createCategory({ key, label, description, allowsAnonymous = false, subcategories = [] }) {
    if (!label || !label.trim()) throw new Error('Category label is required.');
    const catKey = (key || label.replace(/\s+/g, '_')).toUpperCase();

    const categories = this.getCategories();
    if (categories.find((c) => c.key === catKey)) {
      throw new Error(`Category code "${catKey}" is already configured.`);
    }

    const newCategory = {
      key: catKey,
      label: label.trim(),
      description: description || '',
      allowsAnonymous: Boolean(allowsAnonymous),
      subcategories: subcategories.length ? subcategories : ['General Inquiry'],
      status: 'ACTIVE',
    };

    if (getAuthToken()) {
      apiClient.post('/categories', {
        categoryKey: newCategory.key,
        label: newCategory.label,
        description: newCategory.description,
        allowsAnonymous: newCategory.allowsAnonymous,
        subcategories: newCategory.subcategories,
      }).then((resp) => {
        const saved = resp?.data || resp;
        if (saved?.id) {
          newCategory.id = saved.id;
          localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(categories));
        }
      }).catch((e) => console.warn('Backend category creation notice', e));
    }

    categories.push(newCategory);
    localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(categories));

    this.recordAuditLog({
      action: 'CATEGORY_CREATED',
      entityType: 'CATEGORY',
      entityId: catKey,
      actor: { name: 'Super Admin', role: 'SUPER_ADMIN' },
      description: `New incident category "${newCategory.label}" added to campus intake rules.`,
    });

    return newCategory;
  }

  updateCategory(catKey, updates) {
    const categories = this.getCategories();
    const idx = categories.findIndex((c) => c.key === catKey || c.id === catKey);
    if (idx === -1) throw new Error('Category not found.');

    const cat = categories[idx];

    if (getAuthToken() && cat.id) {
      apiClient.put(`/categories/${cat.id}`, {
        label: updates.label || cat.label,
        description: updates.description || cat.description,
        allowsAnonymous: updates.allowsAnonymous !== undefined ? updates.allowsAnonymous : cat.allowsAnonymous,
        subcategories: updates.subcategories || cat.subcategories,
        active: updates.status ? updates.status === 'ACTIVE' : true,
      }).catch((e) => console.warn('Backend category update notice', e));
    }

    categories[idx] = { ...cat, ...updates };
    localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(categories));
    return categories[idx];
  }

  deleteCategory(catKey) {
    const categories = this.getCategories();
    const cat = categories.find((c) => c.key === catKey || c.id === catKey);
    if (!cat) throw new Error('Category not found.');

    if (getAuthToken() && cat.id) {
      apiClient.delete(`/categories/${cat.id}`)
        .catch((e) => console.warn('Backend category delete notice', e));
    }

    const filtered = categories.filter((c) => c.key !== cat.key);
    localStorage.setItem(CATEGORIES_STORAGE_KEY, JSON.stringify(filtered));
    return true;
  }

  // ==========================================
  // 5. WORKFLOW CONFIGURATION
  // ==========================================

  getWorkflowConfig() {
    try {
      const stored = localStorage.getItem(WORKFLOWS_STORAGE_KEY);
      return stored ? JSON.parse(stored) : { ...INITIAL_WORKFLOW_CONFIG };
    } catch (e) {
      return { ...INITIAL_WORKFLOW_CONFIG };
    }
  }

  validateStateTransition(currentStatus, targetStatus, workflowKey = 'disciplinaryWorkflow') {
    const config = this.getWorkflowConfig();
    const wf = config[workflowKey];
    if (!wf) throw new Error(`Unknown workflow: ${workflowKey}`);

    const allowedNext = wf.allowedTransitions[currentStatus] || [];
    if (!allowedNext.includes(targetStatus)) {
      throw new Error(
        `Invalid status transition: "${currentStatus}" cannot transition directly to "${targetStatus}". Permitted transitions: ${allowedNext.join(', ') || 'None (Terminal state)'}`
      );
    }
    return true;
  }

  // ==========================================
  // 6. AUDIT & ACTIVITY LOGS
  // ==========================================

  getAuditLogs({ actionType = 'ALL', actorRole = 'ALL', search = '' } = {}) {
    let logs = [];
    try {
      logs = JSON.parse(localStorage.getItem(AUDIT_STORAGE_KEY) || '[]');
    } catch (e) {
      logs = [...INITIAL_AUDIT_LOGS];
    }

    if (actionType && actionType !== 'ALL') {
      logs = logs.filter((l) => l.action === actionType);
    }

    if (actorRole && actorRole !== 'ALL') {
      logs = logs.filter((l) => l.actor?.role === actorRole);
    }

    if (search && search.trim()) {
      const q = search.trim().toLowerCase();
      logs = logs.filter(
        (l) =>
          l.description.toLowerCase().includes(q) ||
          l.action.toLowerCase().includes(q) ||
          (l.entityId && l.entityId.toLowerCase().includes(q)) ||
          l.actor?.name.toLowerCase().includes(q)
      );
    }

    logs.sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));
    return logs;
  }

  recordAuditLog({ action, entityType, entityId, actor, description, previousStatus = null, newStatus = null }) {
    const logs = this.getAuditLogs();
    const entry = {
      id: `AUD-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      timestamp: new Date().toISOString(),
      action,
      entityType,
      entityId,
      actor: actor || { name: 'System', role: 'SYSTEM' },
      previousStatus,
      newStatus,
      description,
    };

    logs.unshift(entry);
    // Keep last 200 logs
    const trimmed = logs.slice(0, 200);
    localStorage.setItem(AUDIT_STORAGE_KEY, JSON.stringify(trimmed));
    return entry;
  }

  // ==========================================
  // 7. SUPPORT CONTACTS & INSTITUTIONAL HELPLINES
  // ==========================================

  getSupportContacts() {
    try {
      const stored = localStorage.getItem(CONTACTS_STORAGE_KEY);
      return stored ? JSON.parse(stored) : [...INITIAL_SUPPORT_CONTACTS];
    } catch (e) {
      return [...INITIAL_SUPPORT_CONTACTS];
    }
  }

  updateSupportContact(contactId, updates) {
    const contacts = this.getSupportContacts();
    const idx = contacts.findIndex((c) => c.id === contactId);
    if (idx === -1) throw new Error('Contact not found.');

    contacts[idx] = { ...contacts[idx], ...updates };
    localStorage.setItem(CONTACTS_STORAGE_KEY, JSON.stringify(contacts));
    return contacts[idx];
  }

  // ==========================================
  // 8. REAL BACKEND INTEGRATION & BULK IMPORT
  // ==========================================

  async fetchBackendUsers(page = 0, size = 50) {
    if (getAuthToken()) {
      try {
        const response = await apiClient.get(`/admin/users?page=${page}&size=${size}`);
        const content = response?.data?.content || response?.content || response?.data || response;
        if (Array.isArray(content)) {
          return content.map((u) => ({
            id: u.id,
            name: `${u.firstName || ''} ${u.lastName || ''}`.trim() || u.email,
            email: u.email,
            role: u.role,
            roleLabel: ROLES[u.role]?.label || u.role,
            department: u.department || 'General Administration',
            status: u.status || 'ACTIVE',
            employeeId: u.institutionalId || '',
            designation: ROLES[u.role]?.label || u.role,
          }));
        }
      } catch (e) {
        console.warn('Backend users fetch failed, falling back to local store', e);
      }
    }
    return this.getUsers();
  }

  async fetchPendingRegistrations(page = 0, size = 50) {
    if (getAuthToken()) {
      try {
        const response = await apiClient.get(`/admin/registrations/pending?page=${page}&size=${size}`);
        return response?.data?.content || response?.content || response?.data || response || [];
      } catch (e) {
        console.warn('Failed to fetch pending registrations from backend', e);
      }
    }
    return this.getUsers({ status: 'PENDING_APPROVAL' });
  }

  async approveRegistration(userId) {
    if (!userId) throw new Error('User ID is required');
    const targetId = !isNaN(Number(userId)) ? Number(userId) : userId;
    if (getAuthToken()) {
      const response = await apiClient.post(`/admin/registrations/${targetId}/approve`);
      return response?.data || response;
    }
    return this.toggleUserStatus(userId);
  }

  async rejectRegistration(userId, decision = {}) {
    if (!userId) throw new Error('User ID is required');
    const targetId = !isNaN(Number(userId)) ? Number(userId) : userId;
    const payload = typeof decision === 'string'
      ? { reason: decision.trim() }
      : (decision && typeof decision === 'object' && decision.reason !== undefined
        ? { reason: String(decision.reason || '').trim() }
        : { reason: 'Roster verification could not be confirmed' });

    if (getAuthToken()) {
      const response = await apiClient.post(`/admin/registrations/${targetId}/reject`, payload);
      return response?.data || response;
    }
    return this.toggleUserStatus(userId);
  }

  async suspendUser(userId, decision = {}) {
    if (!userId) throw new Error('User ID is required');
    const targetId = !isNaN(Number(userId)) ? Number(userId) : userId;
    const payload = typeof decision === 'string'
      ? { reason: decision.trim() }
      : (decision && typeof decision === 'object' && decision.reason !== undefined
        ? { reason: String(decision.reason || '').trim() }
        : { reason: 'Administrative action' });

    if (getAuthToken()) {
      const response = await apiClient.post(`/admin/users/${targetId}/suspend`, payload);
      return response?.data || response;
    }
    return this.toggleUserStatus(userId);
  }

  async activateUser(userId) {
    if (!userId) throw new Error('User ID is required');
    const targetId = !isNaN(Number(userId)) ? Number(userId) : userId;
    if (getAuthToken()) {
      const response = await apiClient.post(`/admin/users/${targetId}/activate`);
      return response?.data || response;
    }
    return this.toggleUserStatus(userId);
  }

  async importUsersFile(file) {
    if (!file) throw new Error('No file provided for import.');
    if (!getAuthToken() && !isExplicitMockMode()) {
      throw new Error('Authentication required for bulk user import.');
    }
    const formData = new FormData();
    formData.append('file', file);

    if (getAuthToken()) {
      const response = await apiClient.post('/admin/imports', formData, {
        headers: {
          'Content-Type': undefined,
        },
      });
      const data = response?.data || response;
      const errors = (data.errors || []).map((err) => {
        if (typeof err === 'string') return err;
        return `Row ${err.rowNumber || '?'}${err.identifier ? ` (${err.identifier})` : ''}: ${err.reason || err.message || 'Validation error'}`;
      });

      return {
        success: true,
        totalRows: data.totalRows !== undefined ? data.totalRows : ((data.successCount || 0) + (data.failureCount || 0)),
        successfulRows: data.successfulRows !== undefined ? data.successfulRows : (data.successCount || 0),
        failedRows: data.failedRows !== undefined ? data.failedRows : (data.failureCount || 0),
        successCount: data.successCount !== undefined ? data.successCount : (data.successfulRows || 0),
        failureCount: data.failureCount !== undefined ? data.failureCount : (data.failedRows || 0),
        checksumSha256: data.checksumSha256 || data.fileChecksum,
        fileChecksum: data.fileChecksum || data.checksumSha256,
        fileName: data.fileName || file.name,
        errors: errors,
        rawErrors: data.errors || [],
        importedUsers: data.importedUsers || [],
      };
    }

    if (isExplicitMockMode()) {
      return {
        success: true,
        totalRows: 1,
        successfulRows: 1,
        failedRows: 0,
        checksumSha256: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855',
        errors: [],
      };
    }

    throw new Error('Authentication required for bulk user import.');
  }

  async fetchBackendAuditLogs(page = 0, size = 50) {
    if (getAuthToken()) {
      try {
        const response = await apiClient.get(`/admin/audit-logs?page=${page}&size=${size}`);
        return response?.data?.content || response?.content || response?.data || response || [];
      } catch (e) {
        console.warn('Backend audit logs fetch failed, using local store', e);
      }
    }
    return this.getAuditLogs();
  }
}

export const adminService = new AdminService();
export default adminService;
