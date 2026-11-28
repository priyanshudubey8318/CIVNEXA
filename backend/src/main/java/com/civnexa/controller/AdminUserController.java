package com.civnexa.controller;

import com.civnexa.dto.AccountDecisionRequest;
import com.civnexa.dto.ApiResponse;
import com.civnexa.dto.ImportResultResponse;
import com.civnexa.dto.UserResponse;
import com.civnexa.entity.User;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.CivnexaUserPrincipal;
import com.civnexa.service.AuthService;
import com.civnexa.service.UserImportService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping({"/admin", "/api/v1/admin", "/users", "/api/v1/users"})
public class AdminUserController {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final UserImportService userImportService;

    public AdminUserController(AuthService authService,
                               UserRepository userRepository,
                               DepartmentRepository departmentRepository,
                               UserImportService userImportService) {
        this.authService = authService;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.userImportService = userImportService;
    }

    /**
     * Lists users pending institutional approval.
     */
    @GetMapping("/registrations/pending")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'HOD', 'COORDINATOR', 'STAFF')")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getPendingRegistrations(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<UserResponse> page = authService.getPendingRegistrations(pageable);
        return ResponseEntity.ok(ApiResponse.ok(page, "Pending registrations retrieved successfully"));
    }

    /**
     * Approves a student registration.
     */
    @PostMapping("/registrations/{id}/approve")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'HOD', 'COORDINATOR')")
    public ResponseEntity<ApiResponse<UserResponse>> approveRegistration(
            @PathVariable Long id,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.approveRegistration(id, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "Student registration approved and account activated"));
    }

    /**
     * Rejects an account registration.
     */
    @PostMapping("/registrations/{id}/reject")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'HOD', 'COORDINATOR')")
    public ResponseEntity<ApiResponse<UserResponse>> rejectRegistration(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) AccountDecisionRequest decision,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.rejectRegistration(id, decision, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "Registration rejected successfully"));
    }

    /**
     * Suspends an active user account.
     */
    @PostMapping("/users/{id}/suspend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<UserResponse>> suspendUser(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) AccountDecisionRequest decision,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.suspendUser(id, decision, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "User account suspended successfully"));
    }

    /**
     * Re-activates a suspended/inactive user account.
     */
    @PostMapping("/users/{id}/activate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<UserResponse>> activateUser(
            @PathVariable Long id,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.activateUser(id, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "User account activated successfully"));
    }

    /**
     * Creates an active institutional user directly.
     */
    @PostMapping("/users")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<UserResponse>> createUser(
            @RequestBody com.civnexa.dto.RegisterRequest request,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        if (request == null) {
            throw new com.civnexa.exception.ApiException("User creation request body is required", org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new com.civnexa.exception.ApiException("Name is required", org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new com.civnexa.exception.ApiException("Email is required", org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.createUser(request, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "User created successfully"));
    }

    /**
     * Updates an existing user's details.
     */
    @PutMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<UserResponse>> updateUser(
            @PathVariable Long id,
            @RequestBody com.civnexa.dto.RegisterRequest request,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        UserResponse response = authService.updateUser(id, request, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "User updated successfully"));
    }

    /**
     * Resets a user's password (strictly restricted to SUPER_ADMIN, protects ADM-ROOT-001).
     */
    @PostMapping("/users/{id}/reset-password")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<UserResponse>> resetUserPassword(
            @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, String> body,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        String newPassword = body != null ? body.get("newPassword") : null;
        UserResponse response = authService.adminResetUserPassword(id, newPassword, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "User password reset successfully"));
    }

    /**
     * Safely deletes a user account permanently (strictly restricted to SUPER_ADMIN).
     * Enforces protection against root admin deletion, self-deletion, and foreign-key dependencies.
     */
    @DeleteMapping({"/users/{id}", "/{id}"})
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteUser(
            @PathVariable Long id,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        authService.deleteUser(id, actor);
        return ResponseEntity.ok(ApiResponse.ok(null, "User deleted successfully"));
    }

    /**
     * Search students by name, roll number, or email.
     */
    @GetMapping({"/users/students", "/students"})
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'HOD', 'COORDINATOR', 'FACULTY', 'STAFF', 'COMMITTEE_MEMBER', 'STUDENT')")
    public ResponseEntity<ApiResponse<List<UserResponse>>> searchStudents(
            @RequestParam(value = "query", required = false) String query) {
        List<UserResponse> students = authService.searchStudents(query);
        return ResponseEntity.ok(ApiResponse.ok(students, "Students retrieved successfully"));
    }

    /**
     * Lists institutional users with dynamic search, status/role/department filtering, and pagination.
     */
    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'HOD', 'COORDINATOR', 'STAFF')")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getAllUsers(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "query", required = false) String query,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "role", required = false) com.civnexa.entity.enums.RoleType role,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            @RequestParam(value = "department", required = false) String department,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        String effectiveQuery = search != null && !search.isBlank() ? search.trim() : (query != null && !query.isBlank() ? query.trim() : null);
        String effectiveStatus = status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status) ? status.trim().toUpperCase() : null;
        Long effectiveDeptId = departmentId;
        if (effectiveDeptId == null && department != null && !department.isBlank() && !"ALL".equalsIgnoreCase(department)) {
            try {
                effectiveDeptId = Long.parseLong(department.trim());
            } catch (NumberFormatException ignored) {
                effectiveDeptId = departmentRepository.findByName(department.trim())
                        .or(() -> departmentRepository.findByCode(department.trim()))
                        .or(() -> departmentRepository.findByNameIgnoreCase(department.trim()))
                        .or(() -> departmentRepository.findByCodeIgnoreCase(department.trim()))
                        .map(com.civnexa.entity.Department::getId)
                        .orElse(null);
            }
        }
        Page<UserResponse> page = userRepository.findWithFilters(effectiveStatus, role, effectiveDeptId, effectiveQuery, pageable)
                .map(UserResponse::fromEntity);
        return ResponseEntity.ok(ApiResponse.ok(page, "Users retrieved successfully"));
    }

    /**
     * Bulk user import via CSV, Excel (.xlsx), or JSON files.
     */
    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN', 'COORDINATOR')")
    public ResponseEntity<ApiResponse<ImportResultResponse>> importUsers(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User actor = principal != null ? principal.getUser() : null;
        ImportResultResponse response = userImportService.importUsers(file, actor);
        return ResponseEntity.ok(ApiResponse.ok(response, "Bulk user import processed"));
    }
}
