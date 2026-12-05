import React, { useState, useEffect, useCallback } from 'react';
import AnimatedPage from '../components/common/AnimatedPage';
import PageHeader from '../components/common/PageHeader';
import {
  FileText,
  Download,
  Plus,
  Upload,
  Pencil,
  Trash2,
  X,
  BookOpen,
  AlertCircle,
} from 'lucide-react';
import { useToast } from '../context/ToastContext';
import { useAuth } from '../context/AuthContext';
import { policyService } from '../services/policyService';

const CATEGORY_OPTIONS = [
  'STUDENT_HANDBOOK',
  'ANTI_RAGGING',
  'WOMEN_SAFETY',
  'DISCIPLINARY_PROCEDURES',
  'PLATFORM_GUIDE',
  'EXAMINATIONS',
  'RESIDENCE_HOUSING',
  'GENERAL_POLICY',
];

const EMPTY_FORM = {
  title: '',
  category: 'GENERAL_POLICY',
  version: 'v1.0',
  effectiveDate: new Date().toISOString().slice(0, 10),
  summary: '',
  content: '',
};

export const PoliciesPage = () => {
  const toast = useToast();
  const { currentUser } = useAuth();
  const canManagePolicies = ['SUPER_ADMIN', 'DEAN'].includes(currentUser?.role);

  const [policies, setPolicies] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [downloadingAll, setDownloadingAll] = useState(false);

  // Reader modal state
  const [viewingPolicy, setViewingPolicy] = useState(null);

  // Create/Edit modal state
  const [formOpen, setFormOpen] = useState(false);
  const [editingPolicy, setEditingPolicy] = useState(null);
  const [formData, setFormData] = useState(EMPTY_FORM);
  const [saving, setSaving] = useState(false);

  // Upload file modal state
  const [uploadOpen, setUploadOpen] = useState(false);
  const [uploadFile, setUploadFile] = useState(null);
  const [uploadMeta, setUploadMeta] = useState({
    title: '',
    category: 'GENERAL_POLICY',
    version: 'v1.0',
    effectiveDate: new Date().toISOString().slice(0, 10),
  });
  const [uploading, setUploading] = useState(false);

  // Delete confirmation modal state
  const [deletingPolicy, setDeletingPolicy] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const loadPolicies = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await policyService.getAllPolicies();
      setPolicies(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(err?.response?.data?.message || 'Unable to load institutional policies from the server.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPolicies();
  }, [loadPolicies]);

  const handleDownloadAll = async () => {
    if (downloadingAll) return;
    setDownloadingAll(true);
    try {
      await policyService.downloadAllHandbooks();
      toast.success('Downloaded CIVNEXA-Institutional-Policies-Handbook.txt');
    } catch (err) {
      toast.error(err?.response?.data?.message || 'Failed to download institutional handbook.');
    } finally {
      setDownloadingAll(false);
    }
  };

  const handleDownloadSingle = async (pol) => {
    try {
      await policyService.downloadSinglePolicy(pol);
      toast.success(`Downloaded ${pol.documentCode || 'policy'}.txt`);
    } catch (err) {
      toast.error(err?.response?.data?.message || 'Failed to download policy document.');
    }
  };

  const handleOpenCreate = () => {
    setEditingPolicy(null);
    setFormData(EMPTY_FORM);
    setFormOpen(true);
  };

  const handleOpenEdit = (pol) => {
    setEditingPolicy(pol);
    setFormData({
      title: pol.title || '',
      category: pol.category || 'GENERAL_POLICY',
      version: pol.version || 'v1.0',
      effectiveDate: pol.effectiveDate || new Date().toISOString().slice(0, 10),
      summary: pol.summary || '',
      content: pol.content || '',
    });
    setFormOpen(true);
  };

  const handleSavePolicy = async (e) => {
    e.preventDefault();
    if (!formData.title.trim() || !formData.content.trim()) {
      toast.error('Title and policy content are required.');
      return;
    }
    setSaving(true);
    try {
      if (editingPolicy) {
        await policyService.updatePolicy(editingPolicy.id, formData);
        toast.success('Policy updated and synchronized with AI Knowledge Base.');
      } else {
        await policyService.createPolicy(formData);
        toast.success('New policy created and indexed in AI Knowledge Base.');
      }
      setFormOpen(false);
      setEditingPolicy(null);
      await loadPolicies();
    } catch (err) {
      toast.error(err?.response?.data?.message || 'Failed to save policy.');
    } finally {
      setSaving(false);
    }
  };

  const handleUploadSubmit = async (e) => {
    e.preventDefault();
    if (!uploadFile) {
      toast.error('Please select a .txt, .md, or .pdf file to upload.');
      return;
    }
    setUploading(true);
    try {
      const fd = new FormData();
      fd.append('file', uploadFile);
      fd.append('title', uploadMeta.title.trim() || uploadFile.name.replace(/\.[^/.]+$/, ''));
      fd.append('category', uploadMeta.category);
      fd.append('version', uploadMeta.version);
      fd.append('effectiveDate', uploadMeta.effectiveDate);
      await policyService.uploadPolicyFile(fd);
      toast.success('Policy file uploaded and indexed.');
      setUploadOpen(false);
      setUploadFile(null);
      await loadPolicies();
    } catch (err) {
      toast.error(err?.response?.data?.message || 'Failed to upload policy file.');
    } finally {
      setUploading(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deletingPolicy) return;
    setDeleting(true);
    try {
      await policyService.deletePolicy(deletingPolicy.id);
      toast.success(`Deleted policy ${deletingPolicy.documentCode || deletingPolicy.title}`);
      setDeletingPolicy(null);
      if (viewingPolicy?.id === deletingPolicy.id) {
        setViewingPolicy(null);
      }
      await loadPolicies();
    } catch (err) {
      toast.error(err?.response?.data?.message || 'Failed to delete policy.');
    } finally {
      setDeleting(false);
    }
  };

  return (
    <AnimatedPage>
      <PageHeader
        title="Institutional Policies & Conduct Standards"
        subtitle="Official statutory regulations, academic honesty frameworks, and platform handbooks."
        breadcrumbs={[{ label: 'Policies' }, { label: 'Repository' }]}
        actions={
          <div className="d-flex flex-wrap align-items-center gap-2">
            {canManagePolicies && (
              <>
                <button
                  type="button"
                  onClick={() => setUploadOpen(true)}
                  className="cx-btn cx-btn-outline"
                >
                  <Upload size={15} />
                  <span>Upload File</span>
                </button>
                <button
                  type="button"
                  onClick={handleOpenCreate}
                  className="cx-btn cx-btn-primary"
                >
                  <Plus size={15} />
                  <span>Add Policy</span>
                </button>
              </>
            )}
            <button
              type="button"
              onClick={handleDownloadAll}
              disabled={downloadingAll || policies.length === 0}
              className="cx-btn cx-btn-outline"
            >
              <Download size={15} />
              <span>{downloadingAll ? 'Preparing...' : 'Download All Handbooks'}</span>
            </button>
          </div>
        }
      />

      {error && (
        <div className="alert alert-danger d-flex align-items-center gap-2 mb-3">
          <AlertCircle size={16} />
          <span>{error}</span>
        </div>
      )}

      {loading ? (
        <div className="cx-card p-5 text-center text-muted">
          Loading institutional policies...
        </div>
      ) : policies.length === 0 ? (
        <div className="cx-card p-5 text-center text-muted">
          No active institutional policies found.
        </div>
      ) : (
        <div className="row g-3">
          {policies.map((pol) => (
            <div key={pol.id} className="col-12 col-md-6">
              <div className="cx-card p-4 h-100 d-flex flex-column justify-content-between">
                <div>
                  <div className="d-flex align-items-center justify-content-between gap-2 mb-2">
                    <span className="badge bg-light text-primary border">{pol.category}</span>
                    <span className="cx-font-mono text-muted small">{pol.documentCode}</span>
                  </div>
                  <h3 className="h6 fw-bold text-dark mb-1">{pol.title}</h3>
                  <div className="text-muted small mb-2">{pol.version || 'v1.0'}</div>
                  <p className="small text-muted mb-3" style={{ lineHeight: 1.5 }}>
                    {pol.summary}
                  </p>
                </div>

                <div className="pt-3 border-top d-flex flex-wrap align-items-center justify-content-between gap-2">
                  <span className="small text-muted">
                    Effective: {pol.effectiveDate || 'Active'}
                  </span>
                  <div className="d-flex align-items-center gap-2">
                    {canManagePolicies && (
                      <>
                        <button
                          type="button"
                          onClick={() => handleOpenEdit(pol)}
                          className="cx-btn cx-btn-outline cx-btn-sm"
                          title="Edit Policy"
                        >
                          <Pencil size={13} />
                          <span>Edit</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => setDeletingPolicy(pol)}
                          className="cx-btn cx-btn-outline cx-btn-sm text-danger"
                          title="Delete Policy"
                        >
                          <Trash2 size={13} />
                          <span>Delete</span>
                        </button>
                      </>
                    )}
                    <button
                      type="button"
                      onClick={() => setViewingPolicy(pol)}
                      className="cx-btn cx-btn-outline cx-btn-sm"
                    >
                      <FileText size={13} />
                      <span>View Policy</span>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Policy Document Reader Modal */}
      {viewingPolicy && (
        <div
          className="modal d-block"
          tabIndex="-1"
          role="dialog"
          aria-modal="true"
          style={{ backgroundColor: 'rgba(15, 23, 42, 0.55)', zIndex: 1050 }}
        >
          <div className="modal-dialog modal-lg modal-dialog-scrollable modal-dialog-centered">
            <div className="modal-content border-0 shadow-lg" style={{ borderRadius: '14px' }}>
              <div className="modal-header border-bottom">
                <div>
                  <div className="d-flex align-items-center gap-2 mb-1">
                    <span className="badge bg-primary-subtle text-primary">{viewingPolicy.category}</span>
                    <span className="cx-font-mono small text-muted">{viewingPolicy.documentCode}</span>
                    <span className="small text-muted">• {viewingPolicy.version || 'v1.0'}</span>
                  </div>
                  <h5 className="modal-title fw-bold text-dark d-flex align-items-center gap-2">
                    <BookOpen size={18} className="text-primary" />
                    {viewingPolicy.title}
                  </h5>
                </div>
                <button
                  type="button"
                  className="btn-close"
                  aria-label="Close"
                  onClick={() => setViewingPolicy(null)}
                />
              </div>
              <div className="modal-body p-4">
                <div className="small text-muted mb-3">
                  Effective Date: <strong>{viewingPolicy.effectiveDate || 'Active'}</strong>
                </div>
                <div
                  className="p-3 rounded bg-light border text-dark"
                  style={{ whiteSpace: 'pre-wrap', lineHeight: 1.65, fontSize: '0.94rem' }}
                >
                  {viewingPolicy.content}
                </div>
              </div>
              <div className="modal-footer border-top d-flex justify-content-between">
                <button
                  type="button"
                  className="cx-btn cx-btn-outline"
                  onClick={() => handleDownloadSingle(viewingPolicy)}
                >
                  <Download size={14} />
                  <span>Download This Policy</span>
                </button>
                <button
                  type="button"
                  className="cx-btn cx-btn-primary"
                  onClick={() => setViewingPolicy(null)}
                >
                  Close Reader
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Create / Edit Policy Modal (SUPER_ADMIN / DEAN only) */}
      {formOpen && canManagePolicies && (
        <div
          className="modal d-block"
          tabIndex="-1"
          role="dialog"
          aria-modal="true"
          style={{ backgroundColor: 'rgba(15, 23, 42, 0.55)', zIndex: 1055 }}
        >
          <div className="modal-dialog modal-lg modal-dialog-centered">
            <div className="modal-content border-0 shadow-lg" style={{ borderRadius: '14px' }}>
              <form onSubmit={handleSavePolicy}>
                <div className="modal-header border-bottom">
                  <h5 className="modal-title fw-bold">
                    {editingPolicy ? `Edit Policy (${editingPolicy.documentCode})` : 'Add New Institutional Policy'}
                  </h5>
                  <button
                    type="button"
                    className="btn-close"
                    aria-label="Close"
                    onClick={() => setFormOpen(false)}
                  />
                </div>
                <div className="modal-body p-4">
                  <div className="row g-3">
                    <div className="col-12">
                      <label className="form-label small fw-semibold">Policy Title</label>
                      <input
                        type="text"
                        className="form-control"
                        required
                        value={formData.title}
                        onChange={(e) => setFormData({ ...formData, title: e.target.value })}
                        placeholder="e.g., Campus Digital Access & Privacy Policy"
                      />
                    </div>
                    <div className="col-12 col-md-4">
                      <label className="form-label small fw-semibold">Category</label>
                      <select
                        className="form-select"
                        value={formData.category}
                        onChange={(e) => setFormData({ ...formData, category: e.target.value })}
                      >
                        {CATEGORY_OPTIONS.map((cat) => (
                          <option key={cat} value={cat}>{cat}</option>
                        ))}
                      </select>
                    </div>
                    <div className="col-6 col-md-4">
                      <label className="form-label small fw-semibold">Version</label>
                      <input
                        type="text"
                        className="form-control"
                        value={formData.version}
                        onChange={(e) => setFormData({ ...formData, version: e.target.value })}
                        placeholder="v1.0"
                      />
                    </div>
                    <div className="col-6 col-md-4">
                      <label className="form-label small fw-semibold">Effective Date</label>
                      <input
                        type="text"
                        className="form-control"
                        value={formData.effectiveDate}
                        onChange={(e) => setFormData({ ...formData, effectiveDate: e.target.value })}
                        placeholder="2026-12-01"
                      />
                    </div>
                    <div className="col-12">
                      <label className="form-label small fw-semibold">Short Summary (Optional)</label>
                      <input
                        type="text"
                        className="form-control"
                        value={formData.summary}
                        onChange={(e) => setFormData({ ...formData, summary: e.target.value })}
                        placeholder="Brief one-sentence overview shown on policy cards"
                      />
                    </div>
                    <div className="col-12">
                      <label className="form-label small fw-semibold">Full Policy Content</label>
                      <textarea
                        className="form-control"
                        rows={8}
                        required
                        value={formData.content}
                        onChange={(e) => setFormData({ ...formData, content: e.target.value })}
                        placeholder="Enter full policy sections, rules, and procedures..."
                      />
                    </div>
                  </div>
                </div>
                <div className="modal-footer border-top">
                  <button
                    type="button"
                    className="cx-btn cx-btn-outline"
                    onClick={() => setFormOpen(false)}
                  >
                    Cancel
                  </button>
                  <button type="submit" className="cx-btn cx-btn-primary" disabled={saving}>
                    {saving ? 'Saving...' : editingPolicy ? 'Update Policy' : 'Create Policy'}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
      )}

      {/* File Upload Modal (SUPER_ADMIN / DEAN only) */}
      {uploadOpen && canManagePolicies && (
        <div
          className="modal d-block"
          tabIndex="-1"
          role="dialog"
          aria-modal="true"
          style={{ backgroundColor: 'rgba(15, 23, 42, 0.55)', zIndex: 1055 }}
        >
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content border-0 shadow-lg" style={{ borderRadius: '14px' }}>
              <form onSubmit={handleUploadSubmit}>
                <div className="modal-header border-bottom">
                  <h5 className="modal-title fw-bold">Upload Policy Document</h5>
                  <button
                    type="button"
                    className="btn-close"
                    aria-label="Close"
                    onClick={() => setUploadOpen(false)}
                  />
                </div>
                <div className="modal-body p-4">
                  <div className="mb-3">
                    <label className="form-label small fw-semibold">Document File (.txt, .md, .pdf)</label>
                    <input
                      type="file"
                      className="form-control"
                      accept=".txt,.md,.pdf"
                      required
                      onChange={(e) => setUploadFile(e.target.files?.[0] || null)}
                    />
                  </div>
                  <div className="mb-3">
                    <label className="form-label small fw-semibold">Policy Title</label>
                    <input
                      type="text"
                      className="form-control"
                      value={uploadMeta.title}
                      onChange={(e) => setUploadMeta({ ...uploadMeta, title: e.target.value })}
                      placeholder="Leave blank to use filename"
                    />
                  </div>
                  <div className="row g-2">
                    <div className="col-6">
                      <label className="form-label small fw-semibold">Category</label>
                      <select
                        className="form-select"
                        value={uploadMeta.category}
                        onChange={(e) => setUploadMeta({ ...uploadMeta, category: e.target.value })}
                      >
                        {CATEGORY_OPTIONS.map((cat) => (
                          <option key={cat} value={cat}>{cat}</option>
                        ))}
                      </select>
                    </div>
                    <div className="col-3">
                      <label className="form-label small fw-semibold">Version</label>
                      <input
                        type="text"
                        className="form-control"
                        value={uploadMeta.version}
                        onChange={(e) => setUploadMeta({ ...uploadMeta, version: e.target.value })}
                      />
                    </div>
                    <div className="col-3">
                      <label className="form-label small fw-semibold">Effective</label>
                      <input
                        type="text"
                        className="form-control"
                        value={uploadMeta.effectiveDate}
                        onChange={(e) => setUploadMeta({ ...uploadMeta, effectiveDate: e.target.value })}
                      />
                    </div>
                  </div>
                </div>
                <div className="modal-footer border-top">
                  <button
                    type="button"
                    className="cx-btn cx-btn-outline"
                    onClick={() => setUploadOpen(false)}
                  >
                    Cancel
                  </button>
                  <button type="submit" className="cx-btn cx-btn-primary" disabled={uploading}>
                    {uploading ? 'Uploading...' : 'Upload & Index'}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
      )}

      {/* Delete Confirmation Modal */}
      {deletingPolicy && canManagePolicies && (
        <div
          className="modal d-block"
          tabIndex="-1"
          role="dialog"
          aria-modal="true"
          style={{ backgroundColor: 'rgba(15, 23, 42, 0.55)', zIndex: 1060 }}
        >
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content border-0 shadow-lg" style={{ borderRadius: '14px' }}>
              <div className="modal-header border-bottom">
                <h5 className="modal-title fw-bold text-danger">Delete Institutional Policy</h5>
                <button
                  type="button"
                  className="btn-close"
                  aria-label="Close"
                  onClick={() => setDeletingPolicy(null)}
                />
              </div>
              <div className="modal-body p-4">
                <p className="mb-0">
                  Are you sure you want to permanently delete{' '}
                  <strong>{deletingPolicy.title}</strong> ({deletingPolicy.documentCode})? This will
                  remove it from both the Policies Repository and the AI Active Knowledge Base.
                </p>
              </div>
              <div className="modal-footer border-top">
                <button
                  type="button"
                  className="cx-btn cx-btn-outline"
                  onClick={() => setDeletingPolicy(null)}
                >
                  Cancel
                </button>
                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={handleConfirmDelete}
                  disabled={deleting}
                >
                  {deleting ? 'Deleting...' : 'Confirm Delete'}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </AnimatedPage>
  );
};

export default PoliciesPage;
