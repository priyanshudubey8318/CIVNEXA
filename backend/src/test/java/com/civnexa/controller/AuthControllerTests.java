package com.civnexa.controller;

import com.civnexa.dto.LoginRequest;
import com.civnexa.dto.RegisterRequest;
import com.civnexa.entity.Department;
import com.civnexa.entity.EmailVerification;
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
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class AuthControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private AuthController authController;

    @Autowired
    private com.civnexa.security.LoginRateLimiter loginRateLimiter;

    @Autowired
    private com.civnexa.service.AuthService authService;

    @Autowired
    private com.civnexa.repository.EmailVerificationRepository emailVerificationRepository;

    private User activeStudent;
    private User pendingStudent;
    private User suspendedStudent;
    private Department department;

    @BeforeEach
    void setUp() {
        authController.setPublicRegistrationEnabled(false);
        loginRateLimiter.resetAttempts("127.0.0.1");
        loginRateLimiter.resetAttempts("unknown");

        department = new Department();
        department.setCode("CSE");
        department.setName("Computer Science & Engineering");
        department = departmentRepository.saveAndFlush(department);

        activeStudent = new User();
        activeStudent.setUserReference("STU-2026-11111");
        activeStudent.setName("Aarav Mehta");
        activeStudent.setEmail("aarav.mehta@institution.edu");
        activeStudent.setPasswordHash(passwordEncoder.encode("ValidP@ssw0rd123!"));
        activeStudent.setRole(RoleType.STUDENT);
        activeStudent.setStatus("ACTIVE");
        activeStudent.setDepartment(department);
        activeStudent.setRollNumber("ROLL-AUTH-001");
        activeStudent.setDateOfBirth(java.time.LocalDate.of(2003, 5, 14));
        activeStudent.setSecurityQuestion("What was your first pet's name?");
        activeStudent.setSecurityAnswerHash(passwordEncoder.encode("bruno"));
        activeStudent = userRepository.saveAndFlush(activeStudent);

        pendingStudent = new User();
        pendingStudent.setUserReference("STU-2026-22222");
        pendingStudent.setName("Priya Verma");
        pendingStudent.setEmail("priya.verma@institution.edu");
        pendingStudent.setPasswordHash(passwordEncoder.encode("ValidP@ssw0rd123!"));
        pendingStudent.setRole(RoleType.STUDENT);
        pendingStudent.setStatus("PENDING_VERIFICATION");
        pendingStudent = userRepository.saveAndFlush(pendingStudent);

        suspendedStudent = new User();
        suspendedStudent.setUserReference("STU-2026-33333");
        suspendedStudent.setName("Rohan Das");
        suspendedStudent.setEmail("rohan.das@institution.edu");
        suspendedStudent.setPasswordHash(passwordEncoder.encode("ValidP@ssw0rd123!"));
        suspendedStudent.setRole(RoleType.STUDENT);
        suspendedStudent.setStatus("SUSPENDED");
        suspendedStudent = userRepository.saveAndFlush(suspendedStudent);
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 200 with JWT access token for active user with valid credentials")
    void testSuccessfulLogin() throws Exception {
        String json = "{\"email\":\"aarav.mehta@institution.edu\",\"password\":\"ValidP@ssw0rd123!\"}";

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", is("Authentication successful")))
                .andExpect(jsonPath("$.data.accessToken", notNullValue()))
                .andExpect(jsonPath("$.data.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.data.expiresInMs", is(900000)))
                .andExpect(jsonPath("$.data.user.email", is("aarav.mehta@institution.edu")))
                .andExpect(jsonPath("$.data.user.userReference", is("STU-2026-11111")))
                .andExpect(jsonPath("$.data.user.role", is("STUDENT")))
                .andExpect(jsonPath("$.data.user.status", is("ACTIVE")));
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 401 with generic error for incorrect password")
    void testLoginWithIncorrectPassword() throws Exception {
        String json = "{\"email\":\"aarav.mehta@institution.edu\",\"password\":\"WrongP@ssw0rd123!\"}";

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Invalid email or password")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 401 with generic error for unknown email")
    void testLoginWithUnknownEmail() throws Exception {
        String json = "{\"email\":\"unknown.user@institution.edu\",\"password\":\"ValidP@ssw0rd123!\"}";

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 401 with generic error for PENDING_VERIFICATION account")
    void testLoginWithPendingVerificationAccount() throws Exception {
        String json = "{\"email\":\"priya.verma@institution.edu\",\"password\":\"ValidP@ssw0rd123!\"}";

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 401 with generic error for SUSPENDED account")
    void testLoginWithSuspendedAccount() throws Exception {
        String json = "{\"email\":\"rohan.das@institution.edu\",\"password\":\"ValidP@ssw0rd123!\"}";

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 400 when email or password is missing")
    void testLoginWithMissingFields() throws Exception {
        String jsonNoEmail = "{\"password\":\"ValidP@ssw0rd123!\"}";
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonNoEmail))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));

        String jsonNoPassword = "{\"email\":\"aarav.mehta@institution.edu\"}";
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonNoPassword))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 403 Forbidden when public registration is disabled")
    void testRegisterWhenPublicRegistrationDisabled() throws Exception {
        authController.setPublicRegistrationEnabled(false);

        String json = "{\"name\":\"Kavya Nair\",\"email\":\"kavya.nair@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Public student registration is currently disabled")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 201 with PENDING_APPROVAL status and no token when enabled")
    void testRegisterWhenPublicRegistrationEnabled() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Kavya Nair\",\"email\":\"kavya.nair@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22CSE045\",\"departmentId\":"
                + department.getId()
                + ",\"phone\":\"+91 98111 22334\",\"dateOfBirth\":\"2004-03-15\",\"securityQuestion\":\"What city were you born in?\",\"securityAnswer\":\"Kochi\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.email", is("kavya.nair@institution.edu")))
                .andExpect(jsonPath("$.data.name", is("Kavya Nair")))
                .andExpect(jsonPath("$.data.role", is("STUDENT")))
                .andExpect(jsonPath("$.data.status", is("PENDING_APPROVAL")))
                .andExpect(jsonPath("$.data.phone", is("+91 98111 22334")))
                .andExpect(jsonPath("$.data.dateOfBirth", is("2004-03-15")))
                .andExpect(jsonPath("$.data.securityQuestion", is("What city were you born in?")))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());

        User saved = userRepository.findByEmailIgnoreCase("kavya.nair@institution.edu").orElseThrow();
        assertEquals("+91 98111 22334", saved.getPhone());
        assertTrue(passwordEncoder.matches("kochi", saved.getSecurityAnswerHash()));
    }

    @Test
    @DisplayName("POST /auth/register rejects privileged role registration attempts with HTTP 400")
    void testRegisterPrivilegedRoleRejected() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Malicious Dean\",\"email\":\"fake.dean@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"DEAN\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("exclusively restricted to student accounts")));
    }

    @Test
    @DisplayName("GET /auth/me returns HTTP 200 with current user profile for valid Bearer token")
    void testGetMeWithValidToken() throws Exception {
        String token = jwtTokenProvider.generateToken(activeStudent);

        mockMvc.perform(get("/auth/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.email", is("aarav.mehta@institution.edu")))
                .andExpect(jsonPath("$.data.userReference", is("STU-2026-11111")))
                .andExpect(jsonPath("$.data.role", is("STUDENT")))
                .andExpect(jsonPath("$.data.status", is("ACTIVE")));
    }

    @Test
    @DisplayName("GET /auth/me returns HTTP 401 Unauthorized when Authorization header is absent")
    void testGetMeWithoutToken() throws Exception {
        mockMvc.perform(get("/auth/me")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Unauthorized")));
    }

    @Test
    @DisplayName("GET /auth/me returns HTTP 401 Unauthorized for malformed Bearer token")
    void testGetMeWithMalformedToken() throws Exception {
        mockMvc.perform(get("/auth/me")
                        .header("Authorization", "Bearer invalid.jwt.string")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("GET /auth/me returns HTTP 401 Unauthorized for expired Bearer token")
    void testGetMeWithExpiredToken() throws Exception {
        String expiredToken = jwtTokenProvider.generateTokenWithCustomExpiration(activeStudent, -5000L);

        mockMvc.perform(get("/auth/me")
                        .header("Authorization", "Bearer " + expiredToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("GET /auth/me returns HTTP 401 when account status is transitioned to SUSPENDED in DB")
    void testGetMeWithSuspendedAccountToken() throws Exception {
        String token = jwtTokenProvider.generateToken(activeStudent);

        // Suspend the active user in the authoritative database
        activeStudent.setStatus("SUSPENDED");
        userRepository.saveAndFlush(activeStudent);

        mockMvc.perform(get("/auth/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("Authoritative DB role: token originally generated as STUDENT reflects updated FACULTY role from DB on /auth/me")
    void testAuthoritativeDbRoleVerificationOnGetMe() throws Exception {
        // 1. Generate token while user is STUDENT
        String token = jwtTokenProvider.generateToken(activeStudent);

        // 2. Change role in database to FACULTY
        activeStudent.setRole(RoleType.FACULTY);
        userRepository.saveAndFlush(activeStudent);

        // 3. Send original token to /auth/me
        mockMvc.perform(get("/auth/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.role", is("FACULTY")));
    }

    @Test
    @DisplayName("CORS preflight: OPTIONS request from allowed frontend origin receives CORS headers and HTTP 200")
    void testCorsPreflightOptionsRequestAllowed() throws Exception {
        mockMvc.perform(options("/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization,Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().exists("Access-Control-Allow-Methods"));
    }

    @Test
    @DisplayName("CORS preflight: OPTIONS request from untrusted origin does not receive Access-Control-Allow-Origin")
    void testCorsDisallowedOriginRejected() throws Exception {
        mockMvc.perform(options("/auth/login")
                        .header("Origin", "http://malicious-external-site.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("POST /auth/login returns HTTP 429 Too Many Requests when rate limit threshold is exceeded")
    void testRateLimitExceededReturns429() throws Exception {
        String json = "{\"email\":\"aarav.mehta@institution.edu\",\"password\":\"WrongPassword123!\"}";

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/auth/login")
                            .with(request -> { request.setRemoteAddr("192.168.10.99"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/auth/login")
                        .with(request -> { request.setRemoteAddr("192.168.10.99"); return request; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Too many login attempts")));

        loginRateLimiter.resetAttempts("192.168.10.99");
    }

    @Test
    @DisplayName("POST /auth/change-password changes authenticated user's password and clears passwordChangeRequired")
    void testChangePasswordSuccess() throws Exception {
        activeStudent.setPasswordChangeRequired(true);
        userRepository.saveAndFlush(activeStudent);

        String token = jwtTokenProvider.generateToken(activeStudent);
        String json = "{\"currentPassword\":\"ValidP@ssw0rd123!\",\"newPassword\":\"NewSecurePass2026@\",\"confirmPassword\":\"NewSecurePass2026@\"}";

        mockMvc.perform(post("/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", containsString("Password changed successfully")))
                .andExpect(jsonPath("$.data.passwordChangeRequired", is(false)));

        User reloaded = userRepository.findById(activeStudent.getId()).orElseThrow();
        assertFalse(reloaded.isPasswordChangeRequired());
        assertTrue(passwordEncoder.matches("NewSecurePass2026@", reloaded.getPasswordHash()));
    }

    @Test
    @DisplayName("POST /auth/change-password rejects incorrect current password with HTTP 400")
    void testChangePasswordIncorrectCurrent() throws Exception {
        String token = jwtTokenProvider.generateToken(activeStudent);
        String json = "{\"currentPassword\":\"WrongCurrentPass!1\",\"newPassword\":\"NewSecurePass2026@\",\"confirmPassword\":\"NewSecurePass2026@\"}";

        mockMvc.perform(post("/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Current password is incorrect")));
    }

    @Test
    @DisplayName("POST /auth/change-password rejects mismatching confirmation password with HTTP 400")
    void testChangePasswordMismatch() throws Exception {
        String token = jwtTokenProvider.generateToken(activeStudent);
        String json = "{\"currentPassword\":\"ValidP@ssw0rd123!\",\"newPassword\":\"NewSecurePass2026@\",\"confirmPassword\":\"DifferentPass2026@\"}";

        mockMvc.perform(post("/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("do not match")));
    }

    @Test
    @DisplayName("POST /auth/change-password rejects weak new password with HTTP 400")
    void testChangePasswordWeakNewPassword() throws Exception {
        String token = jwtTokenProvider.generateToken(activeStudent);
        String json = "{\"currentPassword\":\"ValidP@ssw0rd123!\",\"newPassword\":\"weak\",\"confirmPassword\":\"weak\"}";

        mockMvc.perform(post("/auth/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("POST /auth/change-password requires authentication and returns HTTP 401 when token missing")
    void testChangePasswordUnauthenticated() throws Exception {
        String json = "{\"currentPassword\":\"Password123!\",\"newPassword\":\"NewSecurePass2026@\",\"confirmPassword\":\"NewSecurePass2026@\"}";

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("POST /auth/register accepts firstName and lastName and correctly maps combined name and rollNumber")
    void testRegisterWithFirstAndLastName() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"firstName\":\"Rohan\",\"lastName\":\"Verma\",\"email\":\"rohan.verma@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22CSE999\",\"departmentId\":"
                + department.getId()
                + ",\"dateOfBirth\":\"2003-11-20\",\"securityQuestion\":\"What was the name of your first school?\",\"securityAnswer\":\"St. Xavier\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.email", is("rohan.verma@institution.edu")))
                .andExpect(jsonPath("$.data.name", is("Rohan Verma")))
                .andExpect(jsonPath("$.data.status", is("PENDING_APPROVAL")));

        User saved = userRepository.findByEmailIgnoreCase("rohan.verma@institution.edu").orElseThrow();
        assertEquals("Rohan Verma", saved.getName());
        assertEquals("22CSE999", saved.getRollNumber());
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 409 Conflict when registering duplicate email")
    void testRegisterDuplicateEmailReturns409() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Duplicate User\",\"email\":\"aarav.mehta@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22CSE998\",\"departmentId\":"
                + department.getId() + "}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("already registered")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 409 Conflict when registering duplicate institutional ID / roll number")
    void testRegisterDuplicateRollNumberReturns409() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Duplicate Roll Student\",\"email\":\"unique.student@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\""
                + activeStudent.getRollNumber() + "\",\"departmentId\":" + department.getId() + "}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Institutional roll number is already registered")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 400 when departmentId and department name are missing")
    void testRegisterMissingDepartmentReturns400() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"No Dept Student\",\"email\":\"no.dept@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22CSE888\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Academic department is required")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 400 when departmentId does not exist")
    void testRegisterNonExistentDepartmentReturns400() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Bad Dept Student\",\"email\":\"bad.dept@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22CSE887\",\"departmentId\":999999}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Department not found with ID: 999999")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 400 when selected department is inactive")
    void testRegisterInactiveDepartmentReturns400() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        Department inactiveDept = new Department();
        inactiveDept.setCode("INACTIVE_ARCH");
        inactiveDept.setName("Architecture (Decommissioned)");
        inactiveDept.setStatus("INACTIVE");
        inactiveDept = departmentRepository.saveAndFlush(inactiveDept);

        String json = "{\"name\":\"Arch Student\",\"email\":\"arch.student@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"22ARC001\",\"departmentId\":"
                + inactiveDept.getId() + "}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Selected department is inactive")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 400 when institutional ID is missing or empty")
    void testRegisterMissingInstitutionalIdReturns400() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"No Roll Student\",\"email\":\"no.roll@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"   \",\"departmentId\":"
                + department.getId() + "}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Institutional ID / roll number is required")));
    }

    @Test
    @DisplayName("POST /auth/register returns HTTP 400 when institutional ID is malformed or too short")
    void testRegisterMalformedInstitutionalIdReturns400() throws Exception {
        authController.setPublicRegistrationEnabled(true);

        String json = "{\"name\":\"Short Roll Student\",\"email\":\"short.roll@institution.edu\",\"password\":\"Secur3P@ssword2026\",\"role\":\"STUDENT\",\"institutionalId\":\"AB\",\"departmentId\":"
                + department.getId() + "}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("Institutional ID / roll number must be between 3 and 30 characters")));
    }

    @Test
    @DisplayName("POST /auth/recovery-question returns security question for registered email")
    void testForgotPasswordSuccess() throws Exception {
        String json = "{\"email\":\"" + activeStudent.getEmail() + "\"}";

        mockMvc.perform(post("/auth/recovery-question")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.securityQuestion", is("What was your first pet's name?")));
    }

    @Test
    @DisplayName("POST /auth/forgot-password returns HTTP 400 Bad Request on invalid email format")
    void testForgotPasswordInvalidEmailFormat() throws Exception {
        String json = "{\"email\":\"not-a-valid-email\"}";

        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("POST /auth/reset-password resets password with valid DOB and security answer")
    void testResetPasswordSuccess() throws Exception {
        String email = activeStudent.getEmail();
        String resetJson = "{\"email\":\"" + email + "\",\"dateOfBirth\":\"2003-05-14\",\"securityAnswer\":\"  BRUNO  \",\"newPassword\":\"N3wStrongP@ss2026\",\"confirmPassword\":\"N3wStrongP@ss2026\"}";

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", containsString("Password has been reset successfully")));

        // Verify that the user can authenticate with the newly set password
        String loginJson = "{\"email\":\"" + email + "\",\"password\":\"N3wStrongP@ss2026\"}";
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.accessToken", notNullValue()));
    }

    @Test
    @DisplayName("POST /auth/reset-password returns HTTP 400 on wrong DOB or wrong security answer")
    void testResetPasswordWrongDobOrAnswerReturns400() throws Exception {
        String email = activeStudent.getEmail();

        String wrongDobJson = "{\"email\":\"" + email + "\",\"dateOfBirth\":\"2000-01-01\",\"securityAnswer\":\"bruno\",\"newPassword\":\"N3wStrongP@ss2026\",\"confirmPassword\":\"N3wStrongP@ss2026\"}";
        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongDobJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));

        String wrongAnswerJson = "{\"email\":\"" + email + "\",\"dateOfBirth\":\"2003-05-14\",\"securityAnswer\":\"WrongPet\",\"newPassword\":\"N3wStrongP@ss2026\",\"confirmPassword\":\"N3wStrongP@ss2026\"}";
        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongAnswerJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("POST /auth/reset-password returns HTTP 400 when password and confirmation mismatch")
    void testResetPasswordMismatchReturns400() throws Exception {
        String resetJson = "{\"email\":\"" + activeStudent.getEmail() + "\",\"dateOfBirth\":\"2003-05-14\",\"securityAnswer\":\"bruno\",\"newPassword\":\"N3wStrongP@ss2026\",\"confirmPassword\":\"DifferentP@ss2026\"}";

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", containsString("do not match")));
    }

    @Test
    @DisplayName("POST /auth/reset-password returns HTTP 400 on weak password")
    void testResetPasswordWeakReturns400() throws Exception {
        String resetJson = "{\"email\":\"" + activeStudent.getEmail() + "\",\"dateOfBirth\":\"2003-05-14\",\"securityAnswer\":\"bruno\",\"newPassword\":\"weak\",\"confirmPassword\":\"weak\"}";

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)));
    }
}
