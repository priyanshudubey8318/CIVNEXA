import React, { useState, useEffect } from 'react';
import {
  Users,
  Search,
  Filter,
  UserPlus,
  UserCheck,
  UserX,
  Mail,
  Building2,
  Shield,
  Edit2,
  RotateCcw,
  CheckCircle2,
  AlertTriangle,
  Info,
  Upload,
  FileSpreadsheet,
  FileText,
  X,
  ChevronLeft,
  ChevronRight,
  Trash2,
  Copy,
  KeyRound,
} from 'lucide-react';
import AnimatedPage from '../../components/common/AnimatedPage';
import PageHeader from '../../components/common/PageHeader';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import adminService from '../../services/adminService';
import { ROLES } from '../../constants/roles';
import { SECURITY_QUESTIONS } from '../../constants/securityQuestions';

export const UserManagementPage = () => {
  const { currentUser } = useAuth();
  const toast = useToast();

  const [users, setUsers] = useState([]);
  const [isLoadingUsers, setIsLoadingUsers] = useState(false);
  const [pagination, setPagination] = useState({ page: 0, size: 20, totalElements: 0, totalPages: 1 });
  const [searchQuery, setSearchQuery] = useState('');
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [departmentFilter, setDepartmentFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [activeTab, setActiveTab] = useState('directory'); // 'directory' | 'pending'
  const [pendingUsers, setPendingUsers] = useState([]);
  const [isPendingLoading, setIsPendingLoading] = useState(false);
  const [departments, setDepartments] = useState([]);
  const [formDepartmentId, setFormDepartmentId] = useState(null);

  // Modals
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [isEditModalOpen, setIsEditModalOpen] = useState(false);
  const [editingUser, setEditingUser] = useState(null);
  const [isImportModalOpen, setIsImportModalOpen] = useState(false);
  const [importFile, setImportFile] = useState(null);
  const [isImporting, setIsImporting] = useState(false);
  const [importResult, setImportResult] = useState(null);

  // Form states
  const [formName, setFormName] = useState('');
  const [formEmail, setFormEmail] = useState('');
  const [formRole, setFormRole] = useState('FACULTY');
  const [formDepartment, setFormDepartment] = useState('');
  const [formDesignation, setFormDesignation] = useState('');
  const [formEmployeeId, setFormEmployeeId] = useState('');
  const [formPhone, setFormPhone] = useState('');
  const [formPassword, setFormPassword] = useState('');
  const [formDateOfBirth, setFormDateOfBirth] = useState('');
  const [formSecurityQuestion, setFormSecurityQuestion] = useState(SECURITY_QUESTIONS[0]);
  const [formSecurityAnswer, setFormSecurityAnswer] = useState('');

  // Delete & Credentials modal states
  const [userToDelete, setUserToDelete] = useState(null);
  const [isDeleteModalOpen, setIsDeleteModalOpen] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);
  const [isResetPasswordModalOpen, setIsResetPasswordModalOpen] = useState(false);
  const [userToReset, setUserToReset] = useState(null);
  const [resetPasswordInput, setResetPasswordInput] = useState('');
  const [isResettingPassword, setIsResettingPassword] = useState(false);
  const [createdCredentials, setCreatedCredentials] = useState(null);
  const [isCredentialsModalOpen, setIsCredentialsModalOpen] = useState(false);

  const loadUsers = async (page = 0) => {
    setIsLoadingUsers(true);
    try {
      const res = await adminService.fetchUsers({
        search: searchQuery,
        role: roleFilter,
        department: departmentFilter,
        status: statusFilter,
        page,
        size: 20,
        sort: 'createdAt,desc',
      });
      setUsers(res.content || []);
      setPagination({
        page: res.number ?? page,
        size: res.size ?? 20,
        totalElements: res.totalElements ?? (res.content ? res.content.length : 0),
        totalPages: res.totalPages ?? 1,
      });
    } catch (err) {
      console.warn('Backend fetch failed, using local cache:', err);
      const list = adminService.getUsers({
        search: searchQuery,
        role: roleFilter,
        department: departmentFilter,
        status: statusFilter,
      });
      setUsers(list);
      setPagination({
        page: 0,
        size: 20,
        totalElements: list.length,
        totalPages: Math.max(1, Math.ceil(list.length / 20)),
      });
    } finally {
      setIsLoadingUsers(false);
    }
  };

  const loadPendingRegistrations = async () => {
    setIsPendingLoading(true);
    try {
      const list = await adminService.getPendingRegistrations();
      setPendingUsers(list);
    } catch (err) {
      console.warn('Could not load pending registrations', err);
    } finally {
      setIsPendingLoading(false);
    }
  };

  const loadDepartments = async () => {
    try {
      const list = await adminService.syncDepartmentsWithBackend();
      if (Array.isArray(list) && list.length > 0) {
        setDepartments(list);
      }
    } catch (err) {
      const fallback = adminService.getDepartments();
      setDepartments(fallback);
    }
  };

  useEffect(() => {
    loadPendingRegistrations();
    loadDepartments();

    const handleDeptUpdate = () => {
      loadDepartments();
    };
    window.addEventListener('civnexa:departments-updated', handleDeptUpdate);
    return () => window.removeEventListener('civnexa:departments-updated', handleDeptUpdate);
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      loadUsers(0);
    }, 250);
    return () => clearTimeout(timer);
  }, [searchQuery, roleFilter, departmentFilter, statusFilter]);

  const handleApprove = async (id, name) => {
    try {
      await adminService.approveRegistration(id);
      toast.success(`Account for ${name} has been approved and activated.`);
      loadPendingRegistrations();
      await loadUsers(pagination.page);
    } catch (err) {
      toast.error(err.message || 'Failed to approve account.');
    }
  };

  const handleReject = async (id, name) => {
    const reason = window.prompt(`Enter reason for rejecting registration of ${name}:`, 'Roster verification could not be confirmed');
    if (reason === null) return;
    try {
      await adminService.rejectRegistration(id, { reason: reason.trim() });
      toast.info(`Registration for ${name} rejected.`);
      loadPendingRegistrations();
      await loadUsers(pagination.page);
    } catch (err) {
      toast.error(err.message || 'Failed to reject registration.');
    }
  };

  const handleCreateUser = async (e) => {
    e.preventDefault();
    try {
      const created = await adminService.createUser({
        name: formName,
        email: formEmail,
        role: formRole,
        department: formDepartment,
        departmentId: formDepartmentId,
        designation: formDesignation,
        employeeId: formEmployeeId,
        phone: formPhone,
        password: formPassword,
        dateOfBirth: formDateOfBirth || null,
        securityQuestion: formSecurityAnswer.trim() ? formSecurityQuestion : null,
        securityAnswer: formSecurityAnswer.trim() || null,
      });
      toast.success(`User ${formName} created successfully.`);
      setIsCreateModalOpen(false);
      setFormName('');
      setFormEmail('');
      setFormPassword('');
      setFormDesignation('');
      setFormEmployeeId('');
      setFormPhone('');
      setFormDateOfBirth('');
      setFormSecurityQuestion(SECURITY_QUESTIONS[0]);
      setFormSecurityAnswer('');
      loadUsers(0);

      if (created?.temporaryPassword) {
        setCreatedCredentials({
          name: created.name || formName,
          email: created.email || formEmail,
          role: created.role || formRole,
          temporaryPassword: created.temporaryPassword,
        });
        setIsCredentialsModalOpen(true);
      }
    } catch (err) {
      toast.error(err.response?.data?.message || err.message || 'Failed to create user.');
    }
  };

  const openDeleteModal = (u) => {
    setUserToDelete(u);
    setIsDeleteModalOpen(true);
  };

  const openResetPasswordModal = (u) => {
    setUserToReset(u);
    setResetPasswordInput('');
    setIsResetPasswordModalOpen(true);
  };

  const handleConfirmResetPassword = async (e) => {
    e.preventDefault();
    if (!userToReset) return;
    setIsResettingPassword(true);
    try {
      const updated = await adminService.resetUserPassword(
        userToReset.numericId || userToReset.id,
        resetPasswordInput
      );
      toast.success(`Password reset for ${userToReset.name}.`);
      setIsResetPasswordModalOpen(false);
      setCreatedCredentials({
        mode: 'RESET',
        name: updated?.name || userToReset.name,
        email: updated?.email || userToReset.email,
        role: updated?.role || userToReset.role,
        temporaryPassword: updated?.temporaryPassword,
      });
      setUserToReset(null);
      setResetPasswordInput('');
      setIsCredentialsModalOpen(true);
    } catch (err) {
      toast.error(err.response?.data?.message || err.message || 'Failed to reset user password.');
    } finally {
      setIsResettingPassword(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!userToDelete) return;
    setIsDeleting(true);
    try {
      await adminService.deleteUser(userToDelete.numericId || userToDelete.id, currentUser);
      toast.success(`User ${userToDelete.name} has been permanently deleted.`);
      setIsDeleteModalOpen(false);
      setUserToDelete(null);
      await loadUsers(pagination.page);
    } catch (err) {
      const msg = err.response?.data?.message || err.message || 'Failed to delete user.';
      toast.error(msg);
    } finally {
      setIsDeleting(false);
    }
  };

  const handleEditUser = async (e) => {
    e.preventDefault();
    try {
      await adminService.updateUser(editingUser.numericId || editingUser.id, {
        name: formName,
        email: formEmail,
        role: formRole,
        department: formDepartment,
        departmentId: formDepartmentId,
        designation: formDesignation,
        employeeId: formEmployeeId,
        phone: formPhone,
      });
      toast.success('User updated successfully.');
      setIsEditModalOpen(false);
      setEditingUser(null);
      loadUsers(pagination.page);
    } catch (err) {
      toast.error(err.response?.data?.message || err.message || 'Failed to update user.');
    }
  };

  const handleToggleStatus = async (user) => {
    try {
      const updated = await adminService.toggleUserStatus(user.id, currentUser);
      toast.success(`User ${user.name} is now ${updated.status}.`);
      loadUsers(pagination.page);
    } catch (err) {
      toast.error(err.message || 'Status toggle failed.');
    }
  };

  const handleImportSubmit = async (e) => {
    e.preventDefault();
    if (!importFile) {
      toast.error('Please select an Excel (.xlsx), CSV, or JSON file to import.');
      return;
    }
    setIsImporting(true);
    setImportResult(null);
    try {
      const result = await adminService.importUsersFile(importFile);
      setImportResult(result);
      const count = result.successfulRows !== undefined ? result.successfulRows : (result.successCount || 0);
      toast.success(`Import complete: ${count} users imported successfully.`);
      await loadUsers(0);
    } catch (err) {
      toast.error(err.response?.data?.message || err.message || 'Bulk import failed. Please verify the file structure.');
    } finally {
      setIsImporting(false);
    }
  };

  const renderStatusBadge = (status) => {
    const s = (status || 'ACTIVE').toUpperCase();
    switch (s) {
      case 'ACTIVE':
        return <span className="badge bg-success-subtle text-success border border-success-subtle" style={{ fontSize: '0.72rem' }}>Active</span>;
      case 'PENDING_APPROVAL':
        return <span className="badge bg-warning-subtle text-warning-emphasis border border-warning-subtle fw-semibold" style={{ fontSize: '0.72rem' }}>Pending Approval</span>;
      case 'PENDING_VERIFICATION':
        return <span className="badge bg-info-subtle text-info-emphasis border border-info-subtle" style={{ fontSize: '0.72rem' }}>Pending Verification</span>;
      case 'SUSPENDED':
        return <span className="badge bg-danger-subtle text-danger border border-danger-subtle" style={{ fontSize: '0.72rem' }}>Suspended</span>;
      case 'DEACTIVATED':
      case 'INACTIVE':
      default:
        return <span className="badge bg-secondary-subtle text-secondary border border-secondary-subtle" style={{ fontSize: '0.72rem' }}>Inactive</span>;
    }
  };

  const openEditModal = (u) => {
    setEditingUser(u);
    setFormName(u.name || '');
    setFormEmail(u.email || '');
    setFormRole(u.role || 'STUDENT');
    const matchedDept = departments.find(d => 
      (u.departmentId && (d.numericId === u.departmentId || d.id === u.departmentId)) ||
      (d.name && d.name.toLowerCase() === (u.department || '').toLowerCase()) ||
      (d.code && d.code.toLowerCase() === (u.departmentCode || '').toLowerCase())
    );
    setFormDepartment(matchedDept ? matchedDept.name : (u.department || ''));
    setFormDepartmentId(matchedDept ? (matchedDept.numericId || matchedDept.id) : (u.departmentId || null));
    setFormDesignation(u.designation || '');
    setFormEmployeeId(u.employeeId || u.rollNo || '');
    setFormPhone(u.phone || '');
    setIsEditModalOpen(true);
  };

  return (
    <AnimatedPage>
      <PageHeader
        title="User Management & Institutional Accounts"
        subtitle="Manage faculty, student, proctorial, and administrative accounts with role-based access governance."
        breadcrumbs={[{ label: 'Administration' }, { label: 'User Directory' }]}
        badge={
          <span className="badge bg-light text-secondary border px-2.5 py-1 fw-bold" style={{ fontSize: '0.75rem' }}>
            User Directory
          </span>
        }
        actions={
          <div className="d-flex flex-wrap align-items-center gap-2">
            <button
              type="button"
              onClick={() => {
                setImportFile(null);
                setImportResult(null);
                setIsImportModalOpen(true);
              }}
              className="btn btn-outline-secondary btn-sm d-flex align-items-center gap-1.5"
            >
              <Upload size={14} />
              <span>Bulk Import</span>
            </button>
          <button
            type="button"
            onClick={() => {
              setFormName('');
              setFormEmail('');
              setFormRole('FACULTY');
              if (departments.length > 0) {
                setFormDepartment(departments[0].name);
                setFormDepartmentId(departments[0].numericId || departments[0].id);
              } else {
                setFormDepartment('');
                setFormDepartmentId(null);
              }
              setFormDesignation('');
              setFormEmployeeId('');
              setFormPhone('');
              setIsCreateModalOpen(true);
            }}
            className="cx-btn cx-btn-teal"
          >
            <UserPlus size={15} />
            <span>Create User</span>
          </button>
        </div>
      }
      />

      {/* Navigation Tabs */}
      <div className="d-flex align-items-center gap-2 mb-4 border-bottom pb-2">
        <button
          type="button"
          onClick={() => setActiveTab('directory')}
          className={`btn btn-sm ${activeTab === 'directory' ? 'btn-primary' : 'btn-outline-secondary'}`}
        >
          Active Directory ({pagination.totalElements || users.length})
        </button>
        <button
          type="button"
          onClick={() => {
            setActiveTab('pending');
            loadPendingRegistrations();
          }}
          className={`btn btn-sm d-flex align-items-center gap-1.5 ${activeTab === 'pending' ? 'btn-primary' : 'btn-outline-secondary'}`}
        >
          <span>Pending Approvals</span>
          {pendingUsers.length > 0 && (
            <span className="badge bg-danger rounded-pill">{pendingUsers.length}</span>
          )}
        </button>
      </div>

      {activeTab === 'pending' ? (
        <div className="cx-card mb-4">
          <div className="cx-card-header d-flex justify-content-between align-items-center">
            <h2 className="h6 mb-0 fw-bold">Student Registrations Awaiting Institutional Approval</h2>
            <button
              type="button"
              onClick={loadPendingRegistrations}
              className="btn btn-sm btn-outline-secondary"
            >
              <RotateCcw size={13} className="me-1" /> Refresh
            </button>
          </div>
          <div className="cx-card-body p-0">
            {isPendingLoading ? (
              <div className="p-4 text-center text-secondary">Loading pending student registrations...</div>
            ) : pendingUsers.length === 0 ? (
              <div className="p-4 text-center text-muted">
                <CheckCircle2 size={32} className="text-success mb-2 d-block mx-auto" />
                <p className="mb-0 fw-semibold">No student registrations pending approval.</p>
                <small className="text-secondary">All verified student registrations have been reviewed.</small>
              </div>
            ) : (
              <div className="table-responsive">
                <table className="cx-table align-middle">
                  <thead>
                    <tr>
                      <th>Student Name</th>
                      <th>Roll Number</th>
                      <th>Department</th>
                      <th>Email</th>
                      <th>Registration Date</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pendingUsers.map((u) => (
                      <tr key={u.id}>
                        <td>
                          <strong>{u.name}</strong>
                          <span className="badge bg-light text-secondary ms-2">{u.userReference}</span>
                        </td>
                        <td>{u.rollNumber || '—'}</td>
                        <td>{u.departmentName || u.departmentCode || '—'}</td>
                        <td>{u.email}</td>
                        <td>{u.createdAt ? new Date(u.createdAt).toLocaleDateString() : '—'}</td>
                        <td>
                          <div className="d-flex align-items-center gap-1.5">
                            <button
                              type="button"
                              onClick={() => handleApprove(u.numericId || u.id, u.name)}
                              className="btn btn-sm btn-success py-1 px-2.5 d-flex align-items-center gap-1"
                              style={{ fontSize: '0.75rem' }}
                            >
                              <UserCheck size={14} />
                              <span>Approve</span>
                            </button>
                            <button
                              type="button"
                              onClick={() => handleReject(u.numericId || u.id, u.name)}
                              className="btn btn-sm btn-outline-danger py-1 px-2.5 d-flex align-items-center gap-1"
                              style={{ fontSize: '0.75rem' }}
                            >
                              <UserX size={14} />
                              <span>Reject</span>
                            </button>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      ) : (
        <>
          {/* Filter and Search Bar */}
      <div className="cx-card p-3 mb-4">
        <div className="row g-2 align-items-center">
          <div className="col-12 col-md-4">
            <div className="input-group input-group-sm">
              <span className="input-group-text bg-light border-end-0">
                <Search size={14} className="text-secondary" />
              </span>
              <input
                type="text"
                className="form-control border-start-0"
                placeholder="Search by name, email, roll number, or ID..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
            </div>
          </div>

          <div className="col-6 col-md-2">
            <select
              className="form-select form-select-sm"
              value={roleFilter}
              onChange={(e) => setRoleFilter(e.target.value)}
            >
              <option value="ALL">All Roles</option>
              {Object.keys(ROLES).map((r) => (
                <option key={r} value={r}>{r}</option>
              ))}
            </select>
          </div>

          <div className="col-6 col-md-3">
            <select
              className="form-select form-select-sm"
              value={departmentFilter}
              onChange={(e) => setDepartmentFilter(e.target.value)}
            >
              <option value="ALL">All Departments</option>
              {departments.map((d) => (
                <option key={d.id || d.numericId || d.code} value={d.name}>
                  {d.name} ({d.code})
                </option>
              ))}
            </select>
          </div>

          <div className="col-6 col-md-2">
            <select
              className="form-select form-select-sm"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
            >
              <option value="ALL">All Status</option>
              <option value="ACTIVE">Active</option>
              <option value="PENDING_APPROVAL">Pending Approval</option>
              <option value="PENDING_VERIFICATION">Pending Verification</option>
              <option value="SUSPENDED">Suspended</option>
              <option value="DEACTIVATED">Deactivated</option>
            </select>
          </div>

          <div className="col-6 col-md-1 text-end">
            <button
              type="button"
              onClick={() => {
                setSearchQuery('');
                setRoleFilter('ALL');
                setDepartmentFilter('ALL');
                setStatusFilter('ALL');
              }}
              className="btn btn-sm btn-outline-secondary w-100"
              title="Reset Filters"
            >
              <RotateCcw size={13} />
            </button>
          </div>
        </div>
      </div>

      {/* Users Ledger Table */}
      <div className="cx-card mb-4">
        <div className="cx-card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
          <h2 className="h6 mb-0 fw-bold">Institutional Account Directory</h2>
          <div className="d-flex flex-wrap align-items-center gap-2">
            <button
              type="button"
              onClick={() => loadUsers(pagination.page)}
              className="btn btn-sm btn-outline-secondary d-flex align-items-center gap-1"
              disabled={isLoadingUsers}
              title="Refresh directory from server"
            >
              <RotateCcw size={13} className={isLoadingUsers ? 'animate-spin' : ''} />
              <span>Refresh</span>
            </button>
            <span className="badge bg-light text-dark border">
              {pagination.totalElements} Registered Accounts
            </span>
          </div>
        </div>

        <div className="cx-card-body p-0">
          <div className="table-responsive w-100" style={{ overflowX: 'auto' }}>
            <table className="cx-table align-middle mb-0">
              <thead>
                <tr>
                  <th>User Profile</th>
                  <th>Institutional Role</th>
                  <th>Department & Unit</th>
                  <th>Official Email</th>
                  <th>Account Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {isLoadingUsers && users.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="p-4 text-center text-muted">
                      Loading user accounts from server...
                    </td>
                  </tr>
                ) : users.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="p-4 text-center text-muted">
                      No accounts found matching the specified criteria.
                    </td>
                  </tr>
                ) : (
                  users.map((u) => {
                    const isInactive = u.status === 'DEACTIVATED' || u.status === 'INACTIVE' || u.status === 'SUSPENDED';
                    const isPendingApproval = u.status === 'PENDING_APPROVAL';

                    let avatarBg = '#94A3B8';
                    if (u.status === 'ACTIVE') avatarBg = 'var(--cx-teal-700)';
                    else if (isPendingApproval) avatarBg = '#D97706';
                    else if (u.status === 'PENDING_VERIFICATION') avatarBg = '#0284C7';

                    return (
                      <tr key={u.id} className={isInactive ? 'opacity-75 bg-light' : ''}>
                        <td>
                          <div className="d-flex align-items-center gap-2.5">
                            <div
                              className="rounded-circle d-flex align-items-center justify-content-center text-white fw-bold"
                              style={{
                                width: '34px',
                                height: '34px',
                                backgroundColor: avatarBg,
                                fontSize: '0.75rem',
                                flexShrink: 0,
                              }}
                            >
                              {u.avatar || (u.name ? u.name.substring(0, 2).toUpperCase() : 'U')}
                            </div>
                            <div>
                              <strong className="text-dark small d-block">{u.name || u.email || 'User'}</strong>
                              <span className="text-muted" style={{ fontSize: '0.7rem' }}>
                                ID: {u.employeeId || u.rollNo || u.id}
                              </span>
                            </div>
                          </div>
                        </td>
                        <td>
                          <span className="badge bg-secondary-subtle text-secondary" style={{ fontSize: '0.72rem' }}>
                            {u.role}
                          </span>
                          <div className="text-muted" style={{ fontSize: '0.68rem' }}>
                            {u.designation || u.title || (u.role === 'STUDENT' ? 'Enrolled Student' : 'Institutional Staff')}
                          </div>
                        </td>
                        <td>
                          <span
                            className="small text-dark fw-medium d-inline-block text-truncate"
                            style={{ maxWidth: '165px' }}
                            title={u.department || ''}
                          >
                            {u.department}
                          </span>
                        </td>
                        <td>
                          <span
                            className="small cx-font-mono text-muted d-inline-block text-truncate"
                            style={{ maxWidth: '175px' }}
                            title={u.email || ''}
                          >
                            {u.email}
                          </span>
                        </td>
                        <td>
                          {renderStatusBadge(u.status)}
                        </td>
                        <td>
                          <div className="d-flex flex-wrap align-items-center gap-1" style={{ minWidth: '165px', maxWidth: '215px' }}>
                            {isPendingApproval ? (
                              <>
                                <button
                                  type="button"
                                  onClick={() => handleApprove(u.numericId || u.id, u.name)}
                                  className="btn btn-sm btn-success py-0.5 px-2 d-flex align-items-center gap-1"
                                  style={{ fontSize: '0.75rem' }}
                                  title="Approve registration"
                                >
                                  <UserCheck size={12} />
                                  <span>Approve</span>
                                </button>
                                <button
                                  type="button"
                                  onClick={() => handleReject(u.numericId || u.id, u.name)}
                                  className="btn btn-sm btn-outline-danger py-0.5 px-2 d-flex align-items-center gap-1"
                                  style={{ fontSize: '0.75rem' }}
                                  title="Reject registration"
                                >
                                  <UserX size={12} />
                                  <span>Reject</span>
                                </button>
                              </>
                            ) : (
                              <>
                                <button
                                  type="button"
                                  onClick={() => openEditModal(u)}
                                  className="btn btn-sm btn-outline-secondary py-0.5 px-2"
                                  style={{ fontSize: '0.75rem' }}
                                >
                                  <Edit2 size={11} className="me-1" />
                                  <span>Edit</span>
                                </button>

                                <button
                                  type="button"
                                  onClick={() => handleToggleStatus(u)}
                                  className={`btn btn-sm py-0.5 px-2 ${u.status === 'ACTIVE' ? 'btn-outline-danger' : 'btn-outline-success'}`}
                                  style={{ fontSize: '0.75rem' }}
                                >
                                  {u.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
                                </button>

                                {currentUser?.role === 'SUPER_ADMIN' &&
                                  u.userReference !== 'ADM-ROOT-001' && (
                                    <button
                                      type="button"
                                      onClick={() => openResetPasswordModal(u)}
                                      className="btn btn-sm btn-outline-warning text-dark py-0.5 px-2 d-flex align-items-center gap-1"
                                      style={{ fontSize: '0.75rem' }}
                                      title="Reset User Password"
                                    >
                                      <KeyRound size={11} />
                                      <span>Reset Password</span>
                                    </button>
                                )}

                                {currentUser?.role === 'SUPER_ADMIN' &&
                                  u.userReference !== 'ADM-ROOT-001' &&
                                  String(u.id) !== String(currentUser?.id) &&
                                  String(u.numericId) !== String(currentUser?.id) &&
                                  u.email !== currentUser?.email && (
                                    <button
                                      type="button"
                                      onClick={() => openDeleteModal(u)}
                                      className="btn btn-sm btn-outline-danger py-0.5 px-2 d-flex align-items-center gap-1"
                                      style={{ fontSize: '0.75rem' }}
                                      title="Permanently Delete User"
                                    >
                                      <Trash2 size={11} />
                                      <span>Delete</span>
                                    </button>
                                )}
                              </>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>

        {pagination.totalPages > 1 && (
          <div className="cx-card-footer d-flex justify-content-between align-items-center py-2 px-3 border-top bg-light">
            <span className="text-muted small">
              Page {pagination.page + 1} of {pagination.totalPages} ({pagination.totalElements} records)
            </span>
            <div className="d-flex align-items-center gap-1">
              <button
                type="button"
                className="btn btn-sm btn-outline-secondary d-flex align-items-center gap-1"
                disabled={pagination.page <= 0 || isLoadingUsers}
                onClick={() => loadUsers(pagination.page - 1)}
              >
                <ChevronLeft size={13} />
                <span>Prev</span>
              </button>
              <button
                type="button"
                className="btn btn-sm btn-outline-secondary d-flex align-items-center gap-1"
                disabled={pagination.page >= pagination.totalPages - 1 || isLoadingUsers}
                onClick={() => loadUsers(pagination.page + 1)}
              >
                <span>Next</span>
                <ChevronRight size={13} />
              </button>
            </div>
          </div>
        )}
      </div>
      </>
      )}

      {/* Create / Edit User Modal */}
      {(isCreateModalOpen || isEditModalOpen) && (
        <div className="modal show d-block" tabIndex="-1" style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)' }}>
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content shadow-lg border-0 rounded-3">
              <div className="modal-header border-bottom py-3 px-4">
                <h5 className="modal-title fw-bold text-dark mb-0">
                  {isCreateModalOpen ? 'Create New User' : 'Edit User Profile'}
                </h5>
                <button
                  type="button"
                  className="btn-close"
                  onClick={() => {
                    setIsCreateModalOpen(false);
                    setIsEditModalOpen(false);
                  }}
                />
              </div>

              <form onSubmit={isCreateModalOpen ? handleCreateUser : handleEditUser}>
                <div className="modal-body p-4">
                  <div className="mb-3">
                    <label className="cx-form-label fw-bold">Full Name <span className="text-danger">*</span></label>
                    <input
                      type="text"
                      className="form-control form-control-sm"
                      placeholder="e.g. Dr. Rajesh Kumar"
                      value={formName}
                      onChange={(e) => setFormName(e.target.value)}
                      required
                    />
                  </div>

                  <div className="mb-3">
                    <label className="cx-form-label fw-bold">Official University Email <span className="text-danger">*</span></label>
                    <input
                      type="email"
                      className="form-control form-control-sm"
                      placeholder="e.g. rajesh.kumar@civnexa.edu"
                      value={formEmail}
                      onChange={(e) => setFormEmail(e.target.value)}
                      required
                    />
                  </div>

                  <div className="row g-2 mb-3">
                    <div className="col-6">
                      <label className="cx-form-label fw-bold">Role Assignment <span className="text-danger">*</span></label>
                      <select
                        className="form-select form-select-sm"
                        value={formRole}
                        onChange={(e) => setFormRole(e.target.value)}
                      >
                        {Object.keys(ROLES).map((r) => (
                          <option key={r} value={r}>{r}</option>
                        ))}
                      </select>
                    </div>

                    <div className="col-6">
                      <label htmlFor="modal-department" className="cx-form-label fw-bold">Academic Department</label>
                      <select
                        id="modal-department"
                        className="form-select form-select-sm"
                        value={formDepartment}
                        onChange={(e) => {
                          const val = e.target.value;
                          setFormDepartment(val);
                          const matched = departments.find(d => d.name === val || d.code === val);
                          if (matched) {
                            setFormDepartmentId(matched.numericId || matched.id);
                          }
                        }}
                      >
                        {departments.length === 0 ? (
                          <option value="">No departments available</option>
                        ) : (
                          departments.map((d) => (
                            <option key={d.id || d.numericId || d.code} value={d.name}>
                              {d.name} ({d.code})
                            </option>
                          ))
                        )}
                      </select>
                    </div>
                  </div>

                  <div className="row g-2 mb-2">
                    <div className="col-6">
                      <label className="cx-form-label fw-bold">Designation</label>
                      <input
                        type="text"
                        className="form-control form-control-sm"
                        placeholder="e.g. Associate Professor"
                        value={formDesignation}
                        onChange={(e) => setFormDesignation(e.target.value)}
                      />
                    </div>
                    <div className="col-6">
                      <label className="cx-form-label fw-bold">Employee ID / Roll</label>
                      <input
                        type="text"
                        className="form-control form-control-sm"
                        placeholder="e.g. EMP-4019"
                        value={formEmployeeId}
                        onChange={(e) => setFormEmployeeId(e.target.value)}
                      />
                    </div>
                  </div>

                  <div className="mb-2">
                    <label htmlFor="modal-phone" className="cx-form-label fw-bold">Phone Number</label>
                    <input
                      id="modal-phone"
                      type="tel"
                      className="form-control form-control-sm"
                      placeholder="e.g. +91 98765 43210"
                      value={formPhone}
                      onChange={(e) => setFormPhone(e.target.value)}
                    />
                  </div>

                  {isCreateModalOpen && (
                    <>
                      <div className="mb-2">
                        <label className="cx-form-label fw-bold">
                          Initial Password <span className="text-muted fw-normal font-monospace" style={{ fontSize: '0.72rem' }}>(Optional)</span>
                        </label>
                        <input
                          type="text"
                          className="form-control form-control-sm font-monospace"
                          placeholder="Leave blank to auto-generate a secure temporary password"
                          value={formPassword}
                          onChange={(e) => setFormPassword(e.target.value)}
                        />
                        <div className="form-text text-muted" style={{ fontSize: '0.72rem' }}>
                          If left blank, a secure temporary password will be auto-generated and displayed on completion.
                        </div>
                      </div>

                      <div className="row g-2 mb-2">
                        <div className="col-5">
                          <label htmlFor="modal-dob" className="cx-form-label fw-bold">
                            Date of Birth <span className="text-muted fw-normal">(Optional)</span>
                          </label>
                          <input
                            id="modal-dob"
                            type="date"
                            className="form-control form-control-sm"
                            value={formDateOfBirth}
                            onChange={(e) => setFormDateOfBirth(e.target.value)}
                          />
                        </div>
                        <div className="col-7">
                          <label htmlFor="modal-security-question" className="cx-form-label fw-bold">
                            Security Question <span className="text-muted fw-normal">(Optional)</span>
                          </label>
                          <select
                            id="modal-security-question"
                            className="form-select form-select-sm"
                            value={formSecurityQuestion}
                            onChange={(e) => setFormSecurityQuestion(e.target.value)}
                          >
                            {SECURITY_QUESTIONS.map((q) => (
                              <option key={q} value={q}>{q}</option>
                            ))}
                          </select>
                        </div>
                      </div>

                      <div className="mb-2">
                        <label htmlFor="modal-security-answer" className="cx-form-label fw-bold">
                          Security Answer <span className="text-muted fw-normal">(Optional for password recovery)</span>
                        </label>
                        <input
                          id="modal-security-answer"
                          type="text"
                          className="form-control form-control-sm"
                          placeholder="Enter recovery answer (stored securely hashed)"
                          value={formSecurityAnswer}
                          onChange={(e) => setFormSecurityAnswer(e.target.value)}
                        />
                      </div>
                    </>
                  )}
                </div>

                <div className="modal-footer border-top py-2 px-4">
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => {
                      setIsCreateModalOpen(false);
                      setIsEditModalOpen(false);
                      setFormPassword('');
                    }}
                  >
                    Cancel
                  </button>
                  <button type="submit" className="btn btn-teal btn-sm">
                    {isCreateModalOpen ? 'Create User' : 'Save Changes'}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
      )}

      {/* Delete User Confirmation Modal */}
      {isDeleteModalOpen && userToDelete && (
        <div className="modal show d-block" tabIndex="-1" style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)' }}>
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content shadow-lg border-0 rounded-3">
              <div className="modal-header border-bottom py-3 px-4 bg-danger text-white">
                <h5 className="modal-title fw-bold d-flex align-items-center gap-2 mb-0">
                  <AlertTriangle size={18} />
                  <span>Delete User Account</span>
                </h5>
                <button
                  type="button"
                  className="btn-close btn-close-white"
                  disabled={isDeleting}
                  onClick={() => {
                    setIsDeleteModalOpen(false);
                    setUserToDelete(null);
                  }}
                />
              </div>
              <div className="modal-body p-4">
                <p className="text-dark mb-3">
                  Are you sure you want to permanently delete the account for:
                </p>
                <div className="p-3 bg-light rounded border mb-3">
                  <div className="fw-bold text-dark">{userToDelete.name}</div>
                  <div className="text-muted small">{userToDelete.email}</div>
                  <div className="mt-2 d-flex gap-2">
                    <span className="badge bg-secondary-subtle text-secondary small">{userToDelete.role}</span>
                    <span className="badge bg-light text-dark border small">{userToDelete.department || 'No Department'}</span>
                  </div>
                </div>
                <div className="alert alert-warning py-2 px-3 small d-flex gap-2 mb-0">
                  <Info size={16} className="text-warning flex-shrink-0 mt-0.5" />
                  <div>
                    <strong>System Safeguard:</strong> This permanent action removes directory access and verification records. If this user has linked cases, hearings, evidence, or referrals, deletion will be blocked by system integrity rules and you should <strong>Deactivate</strong> the user instead.
                  </div>
                </div>
              </div>
              <div className="modal-footer border-top py-2 px-4">
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  disabled={isDeleting}
                  onClick={() => {
                    setIsDeleteModalOpen(false);
                    setUserToDelete(null);
                  }}
                >
                  Cancel
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm d-flex align-items-center gap-1"
                  disabled={isDeleting}
                  onClick={handleConfirmDelete}
                >
                  <Trash2 size={13} />
                  <span>{isDeleting ? 'Deleting...' : 'Permanently Delete'}</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Reset Password Confirmation Modal */}
      {isResetPasswordModalOpen && userToReset && (
        <div className="modal show d-block" tabIndex="-1" style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)' }}>
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content shadow-lg border-0 rounded-3">
              <div className="modal-header border-bottom py-3 px-4">
                <h5 className="modal-title fw-bold d-flex align-items-center gap-2 mb-0 text-dark">
                  <KeyRound size={18} className="text-warning" />
                  <span>Reset User Password</span>
                </h5>
                <button
                  type="button"
                  className="btn-close"
                  onClick={() => setIsResetPasswordModalOpen(false)}
                  disabled={isResettingPassword}
                />
              </div>
              <form onSubmit={handleConfirmResetPassword}>
                <div className="modal-body p-4">
                  <p className="text-dark small mb-3">
                    Reset login password for <strong>{userToReset.name}</strong> (<code>{userToReset.email}</code>).
                  </p>
                  <div className="mb-2">
                    <label htmlFor="admin-reset-password-input" className="form-label small fw-semibold text-dark">
                      Custom Password (Optional)
                    </label>
                    <input
                      id="admin-reset-password-input"
                      type="text"
                      className="form-control form-control-sm"
                      placeholder="Leave blank to auto-generate temporary password"
                      value={resetPasswordInput}
                      onChange={(e) => setResetPasswordInput(e.target.value)}
                      disabled={isResettingPassword}
                    />
                    <div className="form-text text-muted" style={{ fontSize: '0.72rem' }}>
                      If left blank, a secure one-time password (e.g. <code>Civnexa@123456!</code>) will be generated automatically.
                    </div>
                  </div>
                </div>
                <div className="modal-footer border-top py-2 px-4">
                  <button
                    type="button"
                    className="btn btn-outline-secondary btn-sm"
                    onClick={() => setIsResetPasswordModalOpen(false)}
                    disabled={isResettingPassword}
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    className="btn btn-warning btn-sm fw-semibold text-dark px-3"
                    disabled={isResettingPassword}
                  >
                    {isResettingPassword ? 'Resetting...' : resetPasswordInput.trim() ? 'Set Password' : 'Auto-generate temporary password'}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
      )}

      {/* One-Time Credentials Confirmation Modal */}
      {isCredentialsModalOpen && createdCredentials && (
        <div className="modal show d-block" tabIndex="-1" style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)' }}>
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content shadow-lg border-0 rounded-3">
              <div className="modal-header border-bottom py-3 px-4 bg-teal text-white">
                <h5 className="modal-title fw-bold d-flex align-items-center gap-2 mb-0">
                  <CheckCircle2 size={18} />
                  <span>{createdCredentials.mode === 'RESET' ? 'Password Reset Successfully' : 'Account Created Successfully'}</span>
                </h5>
                <button
                  type="button"
                  className="btn-close btn-close-white"
                  onClick={() => setIsCredentialsModalOpen(false)}
                />
              </div>
              <div className="modal-body p-4">
                <p className="text-dark small mb-3">
                  {createdCredentials.mode === 'RESET'
                    ? 'The user password has been updated. Share these one-time credentials directly with the user:'
                    : 'The user account has been activated and credentials have been dispatched to their email address. You may also copy these initial credentials directly:'}
                </p>

                <div className="p-3 bg-light rounded border mb-3">
                  <div className="mb-2">
                    <span className="text-muted small fw-semibold text-uppercase" style={{ fontSize: '0.7rem' }}>Full Name</span>
                    <div className="fw-bold text-dark">{createdCredentials.name}</div>
                  </div>
                  <div className="mb-2">
                    <span className="text-muted small fw-semibold text-uppercase" style={{ fontSize: '0.7rem' }}>Official University Email</span>
                    <div className="fw-semibold text-dark font-monospace small">{createdCredentials.email}</div>
                  </div>
                  <div className="mb-2">
                    <span className="text-muted small fw-semibold text-uppercase" style={{ fontSize: '0.7rem' }}>Assigned Role</span>
                    <div>
                      <span className="badge bg-secondary-subtle text-secondary">{createdCredentials.role}</span>
                    </div>
                  </div>
                  <div className="mt-3 p-2.5 bg-white rounded border d-flex align-items-center justify-content-between">
                    <div>
                      <span className="text-muted small fw-semibold text-uppercase d-block" style={{ fontSize: '0.7rem' }}>Initial Temporary Password</span>
                      <code className="fw-bold text-teal fs-6">{createdCredentials.temporaryPassword}</code>
                    </div>
                    <button
                      type="button"
                      className="btn btn-sm btn-outline-teal d-flex align-items-center gap-1"
                      onClick={() => {
                        navigator.clipboard.writeText(createdCredentials.temporaryPassword);
                        toast.success('Password copied to clipboard!');
                      }}
                    >
                      <Copy size={13} />
                      <span>Copy</span>
                    </button>
                  </div>
                </div>

                <div className="d-flex align-items-center gap-2">
                  <button
                    type="button"
                    className="btn btn-outline-secondary btn-sm w-100 d-flex align-items-center justify-content-center gap-1"
                    onClick={() => {
                      const fullText = `CIVNEXA Credentials\nName: ${createdCredentials.name}\nEmail: ${createdCredentials.email}\nRole: ${createdCredentials.role}\nPassword: ${createdCredentials.temporaryPassword}\nLogin: http://localhost:5174/login`;
                      navigator.clipboard.writeText(fullText);
                      toast.success('All credentials copied to clipboard!');
                    }}
                  >
                    <Copy size={13} />
                    <span>Copy All Details</span>
                  </button>
                </div>
              </div>
              <div className="modal-footer border-top py-2 px-4">
                <button
                  type="button"
                  className="btn btn-teal btn-sm px-3"
                  onClick={() => setIsCredentialsModalOpen(false)}
                >
                  Done
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
      {/* Bulk Import Modal */}
      {isImportModalOpen && (
        <div
          className="modal show d-block"
          style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)' }}
          tabIndex="-1"
          role="dialog"
          aria-modal="true"
        >
          <div className="modal-dialog modal-dialog-centered modal-lg" role="document">
            <div className="modal-content shadow-lg border-0">
              <div className="modal-header border-bottom py-3 px-4">
                <div className="d-flex align-items-center gap-2">
                  <div className="p-2 bg-primary bg-opacity-10 text-primary rounded-3">
                    <FileSpreadsheet size={20} />
                  </div>
                  <div>
                    <h5 className="modal-title fw-bold text-dark mb-0 fs-6">
                      Bulk Institutional User Import
                    </h5>
                    <p className="text-muted small mb-0" style={{ fontSize: '0.78rem' }}>
                      Upload user roster in Excel (.xlsx), CSV (.csv), or JSON (.json) format
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  className="btn-close"
                  onClick={() => setIsImportModalOpen(false)}
                  aria-label="Close"
                />
              </div>

              <form onSubmit={handleImportSubmit}>
                <div className="modal-body p-4">
                  {!importResult ? (
                    <>
                      <div className="alert alert-info p-3 small mb-3 rounded-3 d-flex align-items-start gap-2">
                        <Info size={16} className="mt-0.5 flex-shrink-0 text-primary" />
                        <div>
                          <strong>Supported Formats & Columns:</strong> File must contain columns: <code>email</code>, <code>role</code> (SUPER_ADMIN, DEAN, HOD, FACULTY, STAFF, COORDINATOR, COMMITTEE_MEMBER, STUDENT), <code>first_name</code>, <code>last_name</code>, <code>department</code>, <code>institutional_id</code>.
                        </div>
                      </div>

                      <div className="mb-3">
                        <label htmlFor="import-roster-file" className="cx-form-label fw-bold">Select Roster File</label>
                        <input
                          id="import-roster-file"
                          type="file"
                          accept=".xlsx,.xls,.csv,.json"
                          className="form-control"
                          onChange={(e) => setImportFile(e.target.files?.[0] || null)}
                          disabled={isImporting}
                          required
                        />
                        <div className="form-text small text-muted">
                          Maximum file size: 10 MB. Server computes and logs SHA-256 checksum for audit compliance.
                        </div>
                      </div>

                      {importFile && (
                        <div className="p-3 bg-light rounded-3 border d-flex align-items-center justify-content-between">
                          <div className="d-flex align-items-center gap-2">
                            <FileText size={18} className="text-primary" />
                            <div>
                              <div className="small fw-bold text-dark">{importFile.name}</div>
                              <div className="text-muted" style={{ fontSize: '0.75rem' }}>
                                {(importFile.size / 1024).toFixed(1)} KB &bull; {importFile.type || 'Institutional Data File'}
                              </div>
                            </div>
                          </div>
                          <span className="badge bg-success bg-opacity-10 text-success border border-success">Ready</span>
                        </div>
                      )}
                    </>
                  ) : (
                    <div className="py-2">
                      <div className="d-flex align-items-center gap-2 mb-3">
                        <CheckCircle2 size={24} className="text-success" />
                        <h6 className="fw-bold mb-0 text-dark">Bulk Import Processed Successfully</h6>
                      </div>

                      <div className="row g-2 mb-3">
                        <div className="col-4">
                          <div className="p-3 bg-light rounded-3 text-center border">
                            <div className="text-muted small">Total Rows</div>
                            <div className="h5 fw-bold mb-0 text-dark">{importResult.totalRows ?? 0}</div>
                          </div>
                        </div>
                        <div className="col-4">
                          <div className="p-3 bg-success bg-opacity-10 rounded-3 text-center border border-success">
                            <div className="text-success small fw-semibold">Imported</div>
                            <div className="h5 fw-bold mb-0 text-success">{importResult.successfulRows ?? importResult.successCount ?? 0}</div>
                          </div>
                        </div>
                        <div className="col-4">
                          <div className="p-3 bg-danger bg-opacity-10 rounded-3 text-center border border-danger">
                            <div className="text-danger small fw-semibold">Failed</div>
                            <div className="h5 fw-bold mb-0 text-danger">{importResult.failedRows ?? importResult.failureCount ?? 0}</div>
                          </div>
                        </div>
                      </div>

                      {(importResult.checksumSha256 || importResult.fileChecksum) && (
                        <div className="p-2.5 bg-light rounded-3 border mb-3">
                          <div className="small text-muted mb-1">Audit SHA-256 Checksum:</div>
                          <code className="small text-break" style={{ fontSize: '0.75rem' }}>
                            {importResult.checksumSha256 || importResult.fileChecksum}
                          </code>
                        </div>
                      )}

                      {importResult.errors && importResult.errors.length > 0 && (
                        <div className="border rounded-3 p-3 bg-light">
                          <div className="small fw-bold text-danger mb-2">Row Failures ({importResult.errors.length}):</div>
                          <ul className="small text-danger mb-0 ps-3">
                            {importResult.errors.map((err, idx) => (
                              <li key={idx} className="mb-1">
                                {typeof err === 'string'
                                  ? err
                                  : `Row ${err.rowNumber || '?'}${err.identifier ? ` (${err.identifier})` : ''}: ${err.reason || err.message || 'Validation error'}`}
                              </li>
                            ))}
                          </ul>
                        </div>
                      )}
                    </div>
                  )}
                </div>

                <div className="modal-footer border-top py-2 px-4">
                  {!importResult ? (
                    <>
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => setIsImportModalOpen(false)}
                        disabled={isImporting}
                      >
                        Cancel
                      </button>
                      <button
                        type="submit"
                        className="cx-btn cx-btn-teal btn-sm"
                        disabled={isImporting || !importFile}
                      >
                        {isImporting ? (
                          <>
                            <span className="spinner-border spinner-border-sm" role="status" aria-hidden="true" />
                            <span>Processing Import...</span>
                          </>
                        ) : (
                          <>
                            <Upload size={14} />
                            <span>Upload & Import</span>
                          </>
                        )}
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      className="cx-btn cx-btn-teal btn-sm"
                      onClick={() => {
                        setIsImportModalOpen(false);
                        setImportFile(null);
                        setImportResult(null);
                        loadUsers(0);
                      }}
                    >
                      Done & View Users
                    </button>
                  )}
                </div>
              </form>
            </div>
          </div>
        </div>
      )}
    </AnimatedPage>
  );
};

export default UserManagementPage;
