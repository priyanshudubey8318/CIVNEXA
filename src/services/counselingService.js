// Student Counseling & Mentorship Service for CIVNEXA Phase FE-4
// Manages counseling referrals, sessions, attendance recording, and welfare follow-ups.

import caseService from './caseService';
import { apiClient, getAuthToken } from './apiClient.js';
import { isExplicitMockMode } from './environment.js';

const STORAGE_KEY = 'civnexa_counseling_referrals_store';

const loadReferrals = () => {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return [];
    }
    return JSON.parse(raw);
  } catch (e) {
    console.error('Failed to parse counseling referrals from storage', e);
    return [];
  }
};

const saveReferrals = (items) => {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(items));
  } catch (e) {
    console.error('Failed to save counseling referrals to storage', e);
  }
};

let currentReferrals = loadReferrals();

export const counselingService = {
  resetMockData: (fixtures = null) => {
    const isTest = typeof process !== 'undefined' && process.env?.NODE_ENV === 'test';
    const testCounseling = isTest && typeof globalThis !== 'undefined' ? globalThis.__CIVNEXA_TEST_FIXTURES__?.counseling : null;
    currentReferrals = fixtures || (testCounseling ? JSON.parse(JSON.stringify(testCounseling)) : []);
    saveReferrals(currentReferrals);
    return currentReferrals;
  },

  clearAllReferrals: () => {
    currentReferrals = [];
    saveReferrals([]);
    return [];
  },

  seedCounselingForTesting: (fixtures = []) => {
    currentReferrals = JSON.parse(JSON.stringify(fixtures || []));
    saveReferrals(currentReferrals);
    return currentReferrals;
  },

  /**
   * Retrieves counseling referrals with role-based masking of confidential clinical notes
   */
  getReferrals: async ({ status = 'ALL', searchQuery = '', currentUser = null } = {}) => {
    await new Promise((r) => setTimeout(r, 40));
    let items = loadReferrals();

    // Mask confidential notes if user is NOT authorized (only COORDINATOR, DEAN, SUPER_ADMIN can view clinical notes)
    const isAuthorizedForClinicalNotes =
      currentUser &&
      (currentUser.role === 'COORDINATOR' ||
        currentUser.role === 'DEAN' ||
        currentUser.role === 'SUPER_ADMIN');

    if (getAuthToken()) {
      try {
        const resp = await apiClient.get('/counseling/referrals');
        const remote = resp?.data || resp;
        if (Array.isArray(remote) && remote.length > 0) {
          const mapped = remote.map((r) => ({
            id: r.referralNumber || String(r.id),
            numericId: r.id,
            referralNumber: r.referralNumber,
            caseId: String(r.caseId || ''),
            caseNumber: r.caseNumber || `CX-2026-${String(r.caseId || '001').padStart(3, '0')}`,
            studentId: r.studentId,
            studentName: r.studentName || 'Student Appellant',
            studentRoll: r.studentEmail ? r.studentEmail.split('@')[0].toUpperCase() : 'N/A',
            studentDepartment: 'General Department',
            reason: r.reason || '',
            priority: r.priority || 'MEDIUM',
            status: r.status === 'SCHEDULED' || r.status === 'IN_PROGRESS' ? 'ACTIVE' : r.status,
            counselor: r.counselorName || 'Counseling Psychologist',
            sessionsCount: (r.sessions || []).length,
            confidentialNotes: isAuthorizedForClinicalNotes
              ? (r.reason || 'Active clinical counseling case.')
              : '[Confidential Clinical Counseling Note — Restricted to Welfare Coordinator & Dean]',
            sessions: (r.sessions || []).map((s) => ({
              id: `CS-${s.id}`,
              date: s.sessionDate,
              time: '14:00',
              venue: 'Counseling Center',
              counselor: r.counselorName || 'Counseling Psychologist',
              type: 'Clinical Counseling & Mentorship',
              attendanceStatus: s.attendanceStatus || 'SCHEDULED',
              sessionStatus: s.attendanceStatus === 'ATTENDED' ? 'COMPLETED' : 'SCHEDULED',
              summary: s.clinicalSummary || '',
            })),
            followups: [],
          }));
          const remoteRefs = new Set(mapped.map((m) => m.referralNumber));
          const localOnly = items.filter((loc) => !remoteRefs.has(loc.referralNumber) && !remoteRefs.has(loc.id));
          items = [...mapped, ...localOnly];
        }
      } catch (e) {
        console.warn('Backend getReferrals fallback to local', e);
      }
    }

    items = items.map((ref) => {
      const copy = { ...ref };
      if (!isAuthorizedForClinicalNotes) {
        copy.confidentialNotes = '[Confidential Clinical Counseling Note — Restricted to Welfare Coordinator & Dean]';
      }
      return copy;
    });

    if (status && status !== 'ALL') {
      items = items.filter((r) => r.status === status);
    }

    if (searchQuery && searchQuery.trim() !== '') {
      const q = searchQuery.toLowerCase().trim();
      items = items.filter(
        (r) =>
          r.caseNumber.toLowerCase().includes(q) ||
          r.studentName.toLowerCase().includes(q) ||
          r.studentRoll.toLowerCase().includes(q) ||
          r.studentDepartment.toLowerCase().includes(q) ||
          r.reason.toLowerCase().includes(q)
      );
    }

    return items;
  },

  getReferralById: async (id, currentUser = null) => {
    await new Promise((r) => setTimeout(r, 20));

    const isAuthorizedForClinicalNotes =
      currentUser &&
      (currentUser.role === 'COORDINATOR' ||
        currentUser.role === 'DEAN' ||
        currentUser.role === 'SUPER_ADMIN');

    if (getAuthToken()) {
      try {
        const resp = await apiClient.get(`/counseling/referrals/${id}`);
        const r = resp?.data || resp;
        if (r && (r.id || r.referralNumber)) {
          return {
            id: r.referralNumber || String(r.id),
            numericId: r.id,
            referralNumber: r.referralNumber,
            caseId: String(r.caseId || ''),
            caseNumber: r.caseNumber || `CX-2026-${String(r.caseId || '001').padStart(3, '0')}`,
            studentId: r.studentId,
            studentName: r.studentName || 'Student Appellant',
            studentRoll: r.studentEmail ? r.studentEmail.split('@')[0].toUpperCase() : 'N/A',
            studentDepartment: 'General Department',
            reason: r.reason || '',
            priority: r.priority || 'MEDIUM',
            status: r.status === 'SCHEDULED' || r.status === 'IN_PROGRESS' ? 'ACTIVE' : r.status,
            counselor: r.counselorName || 'Counseling Psychologist',
            sessionsCount: (r.sessions || []).length,
            confidentialNotes: isAuthorizedForClinicalNotes
              ? (r.reason || 'Active clinical counseling case.')
              : '[Confidential Clinical Counseling Note — Restricted to Welfare Coordinator & Dean]',
            sessions: (r.sessions || []).map((s) => ({
              id: `CS-${s.id}`,
              date: s.sessionDate,
              time: '14:00',
              venue: 'Counseling Center',
              counselor: r.counselorName || 'Counseling Psychologist',
              type: 'Clinical Counseling & Mentorship',
              attendanceStatus: s.attendanceStatus || 'SCHEDULED',
              sessionStatus: s.attendanceStatus === 'ATTENDED' ? 'COMPLETED' : 'SCHEDULED',
              summary: s.clinicalSummary || '',
            })),
            followups: [],
          };
        }
      } catch (e) {
        console.warn('Backend getReferralById fallback to local', e);
      }
    }

    const items = loadReferrals();
    const found = items.find((r) => r.id === id || r.caseId === id || r.caseNumber === id);
    if (!found) throw new Error(`Counseling referral with ID ${id} not found.`);

    const copy = JSON.parse(JSON.stringify(found));
    if (!isAuthorizedForClinicalNotes) {
      copy.confidentialNotes = '[Confidential Clinical Counseling Note — Restricted to Welfare Coordinator & Dean]';
    }
    return copy;
  },

  /**
   * Creates a new referral from an active case or committee review
   */
  createReferral: async ({
    caseId,
    caseNumber,
    studentId,
    studentName,
    studentRoll,
    studentDepartment,
    reason,
    priority = 'MEDIUM',
    referredBy,
  }) => {
    await new Promise((r) => setTimeout(r, 60));

    if (!reason || reason.trim() === '') {
      throw new Error('Referral reason is required.');
    }

    const items = loadReferrals();
    const nowIso = new Date().toISOString();
    const referralId = `REF-2026-${String(items.length + 1).padStart(3, '0')}`;
    const referrerName = referredBy?.name || 'Dean of Student Affairs';

    const newReferral = {
      id: referralId,
      caseId: caseId || 'CX-2026-GEN',
      caseNumber: caseNumber || caseId || 'CX-2026-GEN',
      studentId: studentId || 'STU-GEN',
      studentName: studentName || 'Student Appellant',
      studentRoll: studentRoll || 'N/A',
      studentDepartment: studentDepartment || 'General Department',
      reason: reason.trim(),
      referralDate: nowIso,
      referredBy: `${referrerName} (${referredBy?.role || 'DEAN'})`,
      priority,
      status: 'ACTIVE',
      counselor: 'Pooja Nambiar (Counseling Psychologist)',
      sessionsCount: 0,
      followupDate: null,
      confidentialNotes: 'Initial referral recorded. Intake session appointment pending.',
      sessions: [],
      followups: [],
    };

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required. Please sign in to create a counseling referral.');
      }
      const payload = {
        reason: reason.trim(),
        priority: priority,
      };
      if (typeof caseId === 'number') {
        payload.caseId = caseId;
      } else if (caseId) {
        payload.caseNumber = caseId;
      } else if (caseNumber) {
        payload.caseNumber = caseNumber;
      }
      if (typeof studentId === 'number') {
        payload.studentId = studentId;
      } else if (studentRoll) {
        payload.studentRollOrEmail = studentRoll;
      } else if (typeof studentId === 'string') {
        payload.studentRollOrEmail = studentId;
      }

      const resp = await apiClient.post('/counseling/referrals', payload);
      const saved = resp?.data || resp;
      if (saved?.id) {
        newReferral.numericId = saved.id;
        newReferral.referralNumber = saved.referralNumber || newReferral.id;
        newReferral.id = saved.referralNumber || newReferral.id;
      }
      items.push(newReferral);
      saveReferrals(items);
      currentReferrals = items;

      if (caseId) {
        try {
          await caseService.addInvestigationNote(caseId, {
            noteText: `Student referred to Student Counseling & Wellbeing Center. Reason: ${reason.trim()}. Referred by ${referrerName}.`,
            author: referredBy,
          });
        } catch (e) {
          console.warn('Sync note to caseService:', e);
        }
      }

      return newReferral;
    }

    items.push(newReferral);
    saveReferrals(items);
    currentReferrals = items;

    // Log activity on the case docket
    if (caseId) {
      try {
        await caseService.addInvestigationNote(caseId, {
          noteText: `Student referred to Student Counseling & Wellbeing Center. Reason: ${reason.trim()}. Referred by ${referrerName}.`,
          author: referredBy,
        });
      } catch (e) {
        console.warn('Sync note to caseService:', e);
      }
    }

    return newReferral;
  },

  /**
   * Schedules a new counseling appointment session under a referral
   */
  scheduleSession: async (
    referralId,
    { date, time, venue, counselor, type = 'Behavioral Support & Reflection', notes = '' }
  ) => {
    await new Promise((r) => setTimeout(r, 50));
    const items = loadReferrals();
    const index = items.findIndex((r) => r.id === referralId);
    if (index === -1) throw new Error(`Referral ${referralId} not found.`);

    if (!date || !time) throw new Error('Session date and time are required.');

    const newSession = {
      id: `CS-${Date.now()}`,
      date,
      time,
      venue: venue || 'Counseling Center, Suite B',
      counselor: counselor || 'Pooja Nambiar',
      type,
      attendanceStatus: 'SCHEDULED', // SCHEDULED, ATTENDED, MISSED
      sessionStatus: 'SCHEDULED',    // SCHEDULED, COMPLETED, FOLLOW_UP_REQUIRED, MISSED
      summary: notes || 'Upcoming counseling and mentorship session.',
      followupRequired: false,
      followupDate: null,
      conductedAt: null,
    };

    items[index].sessions = [...(items[index].sessions || []), newSession];
    items[index].sessionsCount = items[index].sessions.length;

    saveReferrals(items);
    currentReferrals = items;
    return newSession;
  },

  /**
   * Records attendance and outcome for a counseling session
   */
  recordSessionAttendance: async (
    referralId,
    sessionId,
    { attendanceStatus, sessionStatus, summary, followupRequired = false, followupDate = null, counselor }
  ) => {
    await new Promise((r) => setTimeout(r, 60));
    const items = loadReferrals();
    const refIndex = items.findIndex((r) => r.id === referralId);
    if (refIndex === -1) throw new Error(`Referral ${referralId} not found.`);

    const sIndex = (items[refIndex].sessions || []).findIndex((s) => s.id === sessionId);
    if (sIndex === -1) throw new Error(`Session ${sessionId} not found.`);

    const nowIso = new Date().toISOString();

    items[refIndex].sessions[sIndex].attendanceStatus = attendanceStatus;
    items[refIndex].sessions[sIndex].sessionStatus = sessionStatus;
    items[refIndex].sessions[sIndex].summary = summary.trim();
    items[refIndex].sessions[sIndex].followupRequired = followupRequired;
    items[refIndex].sessions[sIndex].followupDate = followupDate;
    items[refIndex].sessions[sIndex].conductedAt = nowIso;

    if (followupRequired && followupDate) {
      items[refIndex].followupDate = followupDate;
      const newFollowup = {
        id: `FW-${Date.now()}`,
        date: followupDate,
        objective: `Post-session follow-up review (${summary.substring(0, 40)}...)`,
        status: 'PENDING',
        outcome: '',
      };
      items[refIndex].followups = [...(items[refIndex].followups || []), newFollowup];
    }

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required to record counseling session.');
      }
      const targetRefId = items[refIndex].numericId || referralId;
      await apiClient.post(`/counseling/referrals/${targetRefId}/sessions`, {
        sessionNumber: sIndex + 1,
        sessionDate: nowIso.split('T')[0],
        attendanceStatus: attendanceStatus === 'ATTENDED' ? 'PRESENT' : (attendanceStatus === 'MISSED' ? 'ABSENT' : 'EXCUSED'),
        clinicalSummary: summary.trim(),
      });
      saveReferrals(items);
      currentReferrals = items;
      return items[refIndex].sessions[sIndex];
    }

    saveReferrals(items);
    currentReferrals = items;
    return items[refIndex].sessions[sIndex];
  },

  /**
   * Completes a welfare follow-up check
   */
  completeFollowup: async (referralId, followupId, { outcomeNotes, counselor }) => {
    await new Promise((r) => setTimeout(r, 50));
    const items = loadReferrals();
    const refIndex = items.findIndex((r) => r.id === referralId);
    if (refIndex === -1) throw new Error(`Referral ${referralId} not found.`);

    const fwIndex = (items[refIndex].followups || []).findIndex((f) => f.id === followupId);
    if (fwIndex === -1) throw new Error(`Followup ${followupId} not found.`);

    items[refIndex].followups[fwIndex].status = 'COMPLETED';
    items[refIndex].followups[fwIndex].outcome = outcomeNotes.trim();
    items[refIndex].followups[fwIndex].completedAt = new Date().toISOString();

    saveReferrals(items);
    currentReferrals = items;
    return items[refIndex].followups[fwIndex];
  },

  /**
   * Closes a completed counseling referral
   */
  closeReferral: async (referralId, { summary, closedBy }) => {
    await new Promise((r) => setTimeout(r, 50));
    const items = loadReferrals();
    const refIndex = items.findIndex((r) => r.id === referralId);
    if (refIndex === -1) throw new Error(`Referral ${referralId} not found.`);

    const nowIso = new Date().toISOString();
    items[refIndex].status = 'COMPLETED';
    items[refIndex].closedAt = nowIso;
    items[refIndex].closureSummary = summary.trim();
    items[refIndex].closedBy = closedBy?.name || 'Counseling Psychologist';

    if (!isExplicitMockMode()) {
      if (!getAuthToken()) {
        throw new Error('Authentication required to close referral.');
      }
      const targetRefId = items[refIndex].numericId || referralId;
      await apiClient.post(`/counseling/referrals/${targetRefId}/status`, {
        status: 'COMPLETED',
        remarks: summary.trim(),
      });
      saveReferrals(items);
      currentReferrals = items;
      return items[refIndex];
    }

    saveReferrals(items);
    currentReferrals = items;
    return items[refIndex];
  },

  /**
   * Calculates dynamic metrics for student welfare & counseling dashboards
   */
  getCounselingMetrics: async () => {
    await new Promise((r) => setTimeout(r, 30));
    const items = loadReferrals();
    const activeReferrals = items.filter((r) => r.status === 'ACTIVE').length;
    const completedReferrals = items.filter((r) => r.status === 'COMPLETED').length;

    let scheduledSessions = 0;
    let pendingFollowups = 0;

    items.forEach((r) => {
      (r.sessions || []).forEach((s) => {
        if (s.attendanceStatus === 'SCHEDULED' || s.sessionStatus === 'SCHEDULED') {
          scheduledSessions++;
        }
      });
      (r.followups || []).forEach((f) => {
        if (f.status === 'PENDING') {
          pendingFollowups++;
        }
      });
    });

    const atRiskCount = items.filter(
      (r) => r.priority === 'HIGH' || r.priority === 'CRITICAL'
    ).length;

    return {
      totalReferrals: items.length,
      activeReferrals,
      completedReferrals,
      scheduledSessions,
      pendingFollowups,
      atRiskCount,
    };
  },
};

export default counselingService;
