package com.civnexa.controller;

import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class AdminUserControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Department cseDept;
    private Department meDept;
    private User superAdmin;
    private User pendingStudent;
    private User activeStudent;
    private User facultyUser;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        cseDept = new Department("CSE_AUC", "Computer Science & Engineering", "Dr. Alan Turing", "cse@civnexa.edu", "CSE");
        cseDept.setStatus("ACTIVE");
        cseDept = departmentRepository.saveAndFlush(cseDept);

        meDept = new Department("ME_AUC", "Mechanical Engineering", "Dr. Nikola Tesla", "me@civnexa.edu", "ME");
        meDept.setStatus("ACTIVE");
        meDept = departmentRepository.saveAndFlush(meDept);

        superAdmin = new User();
        superAdmin.setUserReference("ADM-AUC-001");
        superAdmin.setName("Super Administrator");
        superAdmin.setEmail("superadmin.auc@civnexa.edu");
        superAdmin.setPasswordHash(passwordEncoder.encode("SecureAdminP@ss2026"));
        superAdmin.setRole(RoleType.SUPER_ADMIN);
        superAdmin.setStatus("ACTIVE");
        superAdmin.setDepartment(cseDept);
        superAdmin = userRepository.saveAndFlush(superAdmin);
        adminToken = jwtTokenProvider.generateToken(superAdmin);

        pendingStudent = new User();
        pendingStudent.setUserReference("STU-AUC-PENDING");
        pendingStudent.setName("Pending Test Student");
        pendingStudent.setEmail("pending.student@civnexa.edu");
        pendingStudent.setPasswordHash(passwordEncoder.encode("StudentP@ss2026"));
        pendingStudent.setRole(RoleType.STUDENT);
        pendingStudent.setStatus("PENDING_APPROVAL");
        pendingStudent.setRollNumber("ROLL-PENDING-001");
        pendingStudent.setDepartment(cseDept);
        pendingStudent = userRepository.saveAndFlush(pendingStudent);

        activeStudent = new User();
        activeStudent.setUserReference("STU-AUC-ACTIVE");
        activeStudent.setName("Active Test Student");
        activeStudent.setEmail("active.student@civnexa.edu");
        activeStudent.setPasswordHash(passwordEncoder.encode("StudentP@ss2026"));
        activeStudent.setRole(RoleType.STUDENT);
        activeStudent.setStatus("ACTIVE");
        activeStudent.setRollNumber("ROLL-ACTIVE-002");
        activeStudent.setDepartment(meDept);
        activeStudent = userRepository.saveAndFlush(activeStudent);
        studentToken = jwtTokenProvider.generateToken(activeStudent);

        facultyUser = new User();
        facultyUser.setUserReference("FAC-AUC-001");
        facultyUser.setName("Dr. Homi Bhabha");
        facultyUser.setEmail("homi.bhabha@civnexa.edu");
        facultyUser.setPasswordHash(passwordEncoder.encode("FacultyP@ss2026"));
        facultyUser.setRole(RoleType.FACULTY);
        facultyUser.setStatus("ACTIVE");
        facultyUser.setDepartment(cseDept);
        facultyUser = userRepository.saveAndFlush(facultyUser);
    }

    @Test
    @DisplayName("Admin can fetch all users with default descending sort by createdAt")
    void testGetUsersDefault() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content", not(empty())))
                .andExpect(jsonPath("$.data.totalElements", greaterThanOrEqualTo(4)));
    }

    @Test
    @DisplayName("Filter users by status PENDING_APPROVAL returns newly registered pending students")
    void testGetUsersFilterStatusPendingApproval() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("status", "PENDING_APPROVAL")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data.content[*].userReference", hasItem("STU-AUC-PENDING")))
                .andExpect(jsonPath("$.data.content[*].status", everyItem(equalTo("PENDING_APPROVAL"))));
    }

    @Test
    @DisplayName("Filter users by role STUDENT returns both pending and active students")
    void testGetUsersFilterRoleStudent() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("role", "STUDENT")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content[*].userReference", hasItems("STU-AUC-PENDING", "STU-AUC-ACTIVE")))
                .andExpect(jsonPath("$.data.content[*].role", everyItem(equalTo("STUDENT"))));
    }

    @Test
    @DisplayName("Filter users by department returns only department members")
    void testGetUsersFilterDepartment() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("departmentId", String.valueOf(meDept.getId()))
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content[*].userReference", hasItem("STU-AUC-ACTIVE")))
                .andExpect(jsonPath("$.data.content[*].userReference", not(hasItem("STU-AUC-PENDING"))));
    }

    @Test
    @DisplayName("Search users by query matches name, email, roll number, or user reference")
    void testGetUsersSearchQuery() throws Exception {
        // Search by roll number
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("search", "ROLL-PENDING-001")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].userReference", equalTo("STU-AUC-PENDING")))
                .andExpect(jsonPath("$.data.content[0].status", equalTo("PENDING_APPROVAL")));

        // Search by email prefix
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("query", "pending.student")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].email", equalTo("pending.student@civnexa.edu")));
    }

    @Test
    @DisplayName("Non-administrative role (STUDENT) is forbidden from accessing /admin/users")
    void testGetUsersForbiddenForStudent() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Unauthenticated request is rejected with 401 Unauthorized")
    void testGetUsersUnauthorizedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Admin approving pending registration transitions status to ACTIVE")
    void testApprovePendingRegistration() throws Exception {
        mockMvc.perform(post("/api/v1/admin/registrations/" + pendingStudent.getId() + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.status", equalTo("ACTIVE")));

        User updated = userRepository.findById(pendingStudent.getId()).orElseThrow();
        assertEquals("ACTIVE", updated.getStatus());
    }

    @Test
    @DisplayName("Admin creates user with departmentId and filters by department string parameter")
    void testCreateUserWithDepartmentAndFilter() throws Exception {
        String json = "{\"name\":\"Prof. Ada Lovelace\",\"email\":\"ada.lovelace@civnexa.edu\",\"role\":\"FACULTY\",\"departmentId\":"
                + meDept.getId() + ",\"phone\":\"+91 99001 12233\",\"password\":\"TempPassword@123\"}";

        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.email", equalTo("ada.lovelace@civnexa.edu")))
                .andExpect(jsonPath("$.data.phone", equalTo("+91 99001 12233")))
                .andExpect(jsonPath("$.data.departmentId", equalTo(meDept.getId().intValue())));

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("department", meDept.getCode())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content[*].email", hasItem("ada.lovelace@civnexa.edu")));
    }

    @Test
    @DisplayName("Admin creating user with duplicate roll number returns 409 Conflict")
    void testCreateUserWithDuplicateRollNumberReturns409() throws Exception {
        String json = "{\"name\":\"Duplicate Roll Student\",\"email\":\"dup.roll@civnexa.edu\",\"role\":\"STUDENT\",\"rollNumber\":\"ROLL-ACTIVE-002\",\"departmentId\":"
                + meDept.getId() + ",\"password\":\"TempPassword@123\"}";

        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("Institutional roll number is already registered")));
    }

    @Test
    @DisplayName("Admin creating user with inactive department returns 400 Bad Request")
    void testCreateUserWithInactiveDepartmentReturns400() throws Exception {
        Department inactive = new Department();
        inactive.setCode("INACTIVE_DEPT");
        inactive.setName("Decommissioned Dept");
        inactive.setStatus("INACTIVE");
        inactive = departmentRepository.saveAndFlush(inactive);

        String json = "{\"name\":\"New Person\",\"email\":\"new.person@civnexa.edu\",\"role\":\"FACULTY\",\"departmentId\":"
                + inactive.getId() + ",\"password\":\"TempPassword@123\"}";

        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("Selected department is inactive")));
    }

    @Test
    @DisplayName("Admin creating user with non-existent departmentId returns 400 Bad Request")
    void testCreateUserWithNonExistentDepartmentReturns400() throws Exception {
        String json = "{\"name\":\"Ghost Dept Person\",\"email\":\"ghost.person@civnexa.edu\",\"role\":\"FACULTY\",\"departmentId\":999999,\"password\":\"TempPassword@123\"}";

        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("Department not found with ID: 999999")));
    }

    @Test
    @DisplayName("POST /api/v1/admin/imports with Super Admin imports users and returns 200")
    void testImportUsersWithAdminRoleReturns200() throws Exception {
        String csv = "name,email,role,roll_number,department\n" +
                "Batch Alice,batch.alice@civnexa.edu,STUDENT,ROLL-BATCH-001," + cseDept.getCode() + "\n" +
                "Batch Bob,batch.bob@civnexa.edu,STUDENT,ROLL-BATCH-002," + meDept.getCode() + "\n";

        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "batch_users.csv",
                "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/admin/imports")
                        .file(file)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.totalRows", equalTo(2)))
                .andExpect(jsonPath("$.data.successCount", equalTo(2)))
                .andExpect(jsonPath("$.data.failureCount", equalTo(0)));
    }

    @Test
    @DisplayName("POST /api/v1/admin/imports with Student role returns 403 Forbidden")
    void testImportUsersWithStudentRoleReturns403() throws Exception {
        String csv = "name,email,role\nStudent X,student.x@civnexa.edu,STUDENT\n";
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "unauthorized.csv",
                "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/admin/imports")
                        .file(file)
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/users/{id} successfully deletes unlinked user")
    void testDeleteUserSuccess() throws Exception {
        User tempUser = new User();
        tempUser.setUserReference("STU-TEMP-TO-DELETE");
        tempUser.setName("Temporary Student");
        tempUser.setEmail("temp.student@civnexa.edu");
        tempUser.setPasswordHash(passwordEncoder.encode("StudentP@ss2026"));
        tempUser.setRole(RoleType.STUDENT);
        tempUser.setStatus("ACTIVE");
        tempUser.setRollNumber("ROLL-TEMP-DELETE");
        tempUser.setDepartment(meDept);
        tempUser = userRepository.saveAndFlush(tempUser);

        mockMvc.perform(delete("/api/v1/admin/users/" + tempUser.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.message", containsString("User deleted successfully")));

        assertEquals(false, userRepository.findById(tempUser.getId()).isPresent());
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/users/{id} on root admin returns 403 Forbidden")
    void testDeleteRootAdminReturns403() throws Exception {
        User rootAdmin = new User();
        rootAdmin.setUserReference("ADM-ROOT-001");
        rootAdmin.setName("Super Root Administrator");
        rootAdmin.setEmail("root.admin@civnexa.edu");
        rootAdmin.setPasswordHash(passwordEncoder.encode("SecureRootP@ss2026"));
        rootAdmin.setRole(RoleType.SUPER_ADMIN);
        rootAdmin.setStatus("ACTIVE");
        rootAdmin = userRepository.saveAndFlush(rootAdmin);

        mockMvc.perform(delete("/api/v1/admin/users/" + rootAdmin.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("ADM-ROOT-001")));
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/users/{id} by Student role returns 403 Forbidden")
    void testDeleteUserWithStudentRoleReturns403() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/users/" + activeStudent.getId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/users/{id} deleting oneself returns 400 Bad Request")
    void testDeleteSelfReturns400() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/users/" + superAdmin.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("You cannot delete your own active administrator account")));
    }

    @Test
    @DisplayName("POST /api/v1/admin/users/{id}/reset-password auto-generates temporary password for SUPER_ADMIN")
    void testResetUserPasswordAutoGeneratesTemporaryPassword() throws Exception {
        String responseJson = mockMvc.perform(post("/api/v1/admin/users/" + activeStudent.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.temporaryPassword", matchesPattern("^Civnexa@\\d{6}!$")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String tempPassword = com.jayway.jsonpath.JsonPath.read(responseJson, "$.data.temporaryPassword");
        String loginJson = "{\"email\":\"" + activeStudent.getEmail() + "\",\"password\":\"" + tempPassword + "\"}";
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)));
    }

    @Test
    @DisplayName("POST /api/v1/admin/users/{id}/reset-password accepts custom newPassword")
    void testResetUserPasswordWithCustomPassword() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/" + activeStudent.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"CustomAdminReset@2026!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.temporaryPassword", equalTo("CustomAdminReset@2026!")));
    }

    @Test
    @DisplayName("POST /api/v1/admin/users/{id}/reset-password on ADM-ROOT-001 returns 403 Forbidden")
    void testResetRootAdminPasswordReturns403() throws Exception {
        User rootAdmin = new User();
        rootAdmin.setUserReference("ADM-ROOT-001");
        rootAdmin.setName("Super Root Administrator");
        rootAdmin.setEmail("root.reset@civnexa.edu");
        rootAdmin.setPasswordHash(passwordEncoder.encode("SecureRootP@ss2026"));
        rootAdmin.setRole(RoleType.SUPER_ADMIN);
        rootAdmin.setStatus("ACTIVE");
        rootAdmin = userRepository.saveAndFlush(rootAdmin);

        mockMvc.perform(post("/api/v1/admin/users/" + rootAdmin.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("ADM-ROOT-001")));
    }

    @Test
    @DisplayName("POST /api/v1/admin/users/{id}/reset-password by non-SUPER_ADMIN returns 403 Forbidden")
    void testResetUserPasswordNonSuperAdminReturns403() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/" + activeStudent.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }
}
