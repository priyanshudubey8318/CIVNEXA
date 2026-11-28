# CIVNEXA Live System Integration Report

**Branch:** `fix/live-system-integration`  
**Date:** 2026-11-28  

## 1. Project & Environment Overview

| Component | Configuration / Details |
| :--- | :--- |
| **Frontend** | React + Vite (`http://localhost:5174`) |
| **Backend** | Spring Boot `4.1.2` / Java `25.0.4.1` (`http://localhost:8080/api/v1`) |
| **Database** | Native MySQL `8.0.43` (schema: `civnexa`) — no Docker |
| **Migrations** | Flyway `V1` through `V8` (`V8__add_dob_and_security_question_to_users.sql` applied, `success = 1`) |
| **Email / SMTP** | Not required for registration, admin provisioning, or password recovery |

---

## 2. Completed Integration Milestones (`fix/live-system-integration`)

| Commit | Summary |
| :--- | :--- |
| `a9ad6cb` | Harmonized `AccountDecisionRequest` contract and rejection payload handling |
| `8b14622` | Synchronized dynamic department options across frontend forms |
| `8afa995` | Audited and enforced institutional ID and department validation across registration and user creation |
| `a234123` | Repaired bulk user import pipeline with dynamic mapping, department resolution, and transaction isolation |
| `dd5fde2` | Repaired Report Incident navigation, dynamic department binding, evidence intake, and MySQL persistence |
| `7b032c7` | Audited and enforced 8-role institutional RBAC, token revocation, and directory privacy |
| `2a3768b` | Aligned hearing status enum deserialization and service payload contracts |
| `41be122` | Fixed Super Admin overview toggle, synced dashboard KPIs, and added safe user deletion + temporary credentials modal |
| `d5773c1` | Replaced demo QR scanner with live camera/file `Html5Qrcode` scanner and RBAC-enforced backend verification |
| `dc71436` | Eliminated all simulated/random-student QR triggers and wired every QR button to `/scanner` |
| `3af3cc8` | Wired live `Html5Qrcode` scan directly into `/cases/create` with automatic student and department auto-fill |
| `38cbec5` | Removed email OTP verification completely and implemented DOB + Security Question password recovery (Flyway V8) |
| **Current** | Added Super Admin **Reset Password** action in User Management (`POST /api/v1/admin/users/{id}/reset-password`) and generated this report |

---

## 3. Admin "Reset Password" Implementation Details

- **Backend Endpoint:** `POST /api/v1/admin/users/{id}/reset-password`
  - Restricted strictly to `SUPER_ADMIN` (`@PreAuthorize("hasRole('SUPER_ADMIN')")` + service-layer actor role check).
  - Protects root administrator `ADM-ROOT-001` with `HTTP 403 Forbidden`.
  - Accepts optional `{ "newPassword": "..." }`; when omitted or blank, auto-generates a complexity-compliant temporary password (`Civnexa@<6-digits>!`).
  - Validates password complexity via `PasswordValidator.validate(...)`, BCrypt-hashes into `users.password_hash`, records an `ADMIN_PASSWORD_RESET` audit event, and returns `UserResponse` with transient `temporaryPassword` (plaintext is never persisted).
- **Frontend UI & Service:**
  - Added `adminService.resetUserPassword(userId, newPassword)` in `src/services/adminService.js`.
  - Added a **Reset Password** action button on user rows in `src/pages/admin/UserManagementPage.jsx` (visible only to `SUPER_ADMIN`, hidden for `ADM-ROOT-001`).
  - Added a **Reset User Password** confirmation modal supporting either an optional custom password or auto-generated temporary password, displaying the result in the **One-Time Credentials Modal** with Copy buttons.

### Files Modified / Added in This Commit

- `backend/src/main/java/com/civnexa/controller/AdminUserController.java`
- `backend/src/main/java/com/civnexa/service/AuthService.java`
- `backend/src/test/java/com/civnexa/controller/AdminUserControllerTests.java`
- `src/services/adminService.js`
- `src/pages/admin/UserManagementPage.jsx`
- `src/test/admin-bulk-import.test.jsx`
- `docs/CIVNEXA_LIVE_INTEGRATION_REPORT.md`

---

## 4. Automated Test Results

- **Backend Maven Suite (`cd backend && mvnw.cmd test`):**
  - **258** tests run, **0** failures, **0** errors, **11** skipped (H2 test profile; MySQL-only schema validation tests are `@Disabled` under H2).
  - Includes 4 new JUnit tests in `AdminUserControllerTests` covering auto-generated password reset + login verification, custom password reset, `ADM-ROOT-001` 403 protection, and non-`SUPER_ADMIN` 403 enforcement.
- **Frontend Vitest Suite (`npm test -- --run --maxWorkers=2`):**
  - **16 / 16** test files passed, **193 / 193** tests passed.
  - Includes new Vitest coverage in `src/test/admin-bulk-import.test.jsx` verifying `ADM-ROOT-001` Reset Password button hiding, modal submission, and One-Time Credentials Modal rendering.

---

## 5. Live Native MySQL & Playwright E2E Verification

1. **OTP-Free Registration & DOB + Security Question Recovery (`38cbec5`):**
   - Verified Flyway `V8` applied (`success = 1`) in `civnexa.flyway_schema_history` with SMTP port `1025` offline.
   - Registered a temporary student via `http://localhost:5174/register` -> persisted in `civnexa.users` with `status = 'PENDING_APPROVAL'`, `date_of_birth`, `security_question`, and BCrypt `security_answer_hash`.
   - Approved account, logged in, verified negative DOB check and positive password reset on `/forgot-password`, confirmed old password failure and new password login success, and cleaned up the temporary user (`0` remaining rows).
2. **Admin Reset Password Flow (Current Commit):**
   - Created temporary faculty user (`id=54`) against live backend & MySQL `civnexa`.
   - Opened `http://localhost:5174/admin/users` as Super Admin, clicked **Reset Password**, triggered **Auto-generate temporary password**, and observed the **One-Time Credentials Modal** displaying `Civnexa@683097!`.
   - Verified `POST /api/v1/admin/users/{rootId}/reset-password` for `ADM-ROOT-001` returned `HTTP 403`.
   - Verified on `http://localhost:5174/login` that the old password failed and the newly generated temporary password logged in to `/dashboard`.
   - Cleaned up the temporary test user from `civnexa.users` (`0` remaining rows).
