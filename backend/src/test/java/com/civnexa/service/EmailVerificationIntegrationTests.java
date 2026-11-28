package com.civnexa.service;

import com.civnexa.dto.AccountDecisionRequest;
import com.civnexa.dto.LoginRequest;
import com.civnexa.dto.RegisterRequest;
import com.civnexa.dto.ResetPasswordRequest;
import com.civnexa.dto.UserResponse;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.EmailVerificationRepository;
import com.civnexa.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class EmailVerificationIntegrationTests {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private AuditService auditService;

    private AuthService authService;
    private com.civnexa.entity.Department savedDepartment;

    @BeforeEach
    void setUp() {
        savedDepartment = departmentRepository.save(new com.civnexa.entity.Department("CSE", "Computer Science & Engineering"));
        authService = new AuthService(
                userRepository,
                departmentRepository,
                passwordEncoder,
                emailVerificationRepository,
                emailService,
                auditService
        );
        authService.setJwtSecret("civnexa_test_isolated_secret_key_at_least_256_bits_long_for_test_environment_2026");
    }

    @Test
    @DisplayName("Student registration directly creates PENDING_APPROVAL user with DOB & hashed security answer and no OTP challenge")
    void testRegistrationDirectlyCreatesPendingApprovalWithoutOtp() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Maya Lin");
        req.setEmail("maya.lin@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-001");
        req.setDepartmentId(savedDepartment.getId());
        req.setDateOfBirth(LocalDate.of(2003, 7, 19));
        req.setSecurityQuestion("What city were you born in?");
        req.setSecurityAnswer("  Chennai  ");

        UserResponse res = authService.registerStudent(req);
        assertThat(res.getStatus()).isEqualTo(AuthService.STATUS_PENDING_APPROVAL);
        assertThat(res.getDateOfBirth()).isEqualTo(LocalDate.of(2003, 7, 19));
        assertThat(res.getSecurityQuestion()).isEqualTo("What city were you born in?");

        assertThat(emailVerificationRepository.findTopByEmailOrderByCreatedAtDesc("maya.lin@institution.edu")).isEmpty();

        User saved = userRepository.findByEmailIgnoreCase("maya.lin@institution.edu").orElseThrow();
        assertThat(passwordEncoder.matches("chennai", saved.getSecurityAnswerHash())).isTrue();
    }

    @Test
    @DisplayName("Admin approval transitions PENDING_APPROVAL user to ACTIVE, enabling login")
    void testAdminApprovalLifecycle() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Elena Rostova");
        req.setEmail("elena.rostova@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-005");
        req.setDepartmentId(savedDepartment.getId());
        req.setDateOfBirth(LocalDate.of(2004, 1, 10));
        req.setSecurityQuestion("What was your first pet's name?");
        req.setSecurityAnswer("Milo");

        UserResponse regRes = authService.registerStudent(req);
        assertThat(regRes.getStatus()).isEqualTo(AuthService.STATUS_PENDING_APPROVAL);

        User user = userRepository.findByEmailIgnoreCase("elena.rostova@institution.edu").orElseThrow();

        LoginRequest loginReq = new LoginRequest("elena.rostova@institution.edu", "SecurePass2026!");
        assertThatThrownBy(() -> authService.verifyUserCredentials(loginReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        User adminUser = new User();
        adminUser.setUserReference("ADM-TEST-001");
        adminUser.setName("Admin Tester");
        adminUser.setRole(RoleType.SUPER_ADMIN);

        UserResponse approvedResponse = authService.approveRegistration(user.getId(), adminUser);
        assertThat(approvedResponse.getStatus()).isEqualTo(AuthService.STATUS_ACTIVE);

        User loggedInUser = authService.verifyUserCredentials(loginReq);
        assertThat(loggedInUser.getStatus()).isEqualTo(AuthService.STATUS_ACTIVE);
    }

    @Test
    @DisplayName("Admin rejection transitions user to INACTIVE")
    void testAdminRejectionLifecycle() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Marcus Kane");
        req.setEmail("marcus.kane@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-006");
        req.setDepartmentId(savedDepartment.getId());
        req.setDateOfBirth(LocalDate.of(2003, 12, 5));
        req.setSecurityQuestion("What was the name of your first school?");
        req.setSecurityAnswer("Oakridge");

        authService.registerStudent(req);
        User user = userRepository.findByEmailIgnoreCase("marcus.kane@institution.edu").orElseThrow();

        AccountDecisionRequest decision = new AccountDecisionRequest("Enrollment not verified by registrar");
        UserResponse rejectedResponse = authService.rejectRegistration(user.getId(), decision, null);

        assertThat(rejectedResponse.getStatus()).isEqualTo(AuthService.STATUS_INACTIVE);

        LoginRequest loginReq = new LoginRequest("marcus.kane@institution.edu", "SecurePass2026!");
        assertThatThrownBy(() -> authService.verifyUserCredentials(loginReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    @DisplayName("Password recovery via DOB + security answer resets password and invalidates old password")
    void testDobAndSecurityQuestionPasswordRecovery() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Tara Bell");
        req.setEmail("tara.bell@institution.edu");
        req.setPassword("InitialPass2026!");
        req.setRollNumber("ROLL-VERIF-007");
        req.setDepartmentId(savedDepartment.getId());
        req.setDateOfBirth(LocalDate.of(2003, 9, 21));
        req.setSecurityQuestion("What is your mother's maiden name?");
        req.setSecurityAnswer("Sharma");

        UserResponse regRes = authService.registerStudent(req);
        User adminUser = new User();
        adminUser.setUserReference("ADM-TEST-001");
        adminUser.setName("Admin Tester");
        adminUser.setRole(RoleType.SUPER_ADMIN);
        authService.approveRegistration(regRes.getId(), adminUser);

        java.util.Map<String, String> questionPayload = authService.getRecoveryQuestion("tara.bell@institution.edu");
        assertThat(questionPayload.get("securityQuestion")).isEqualTo("What is your mother's maiden name?");

        ResetPasswordRequest wrongDob = new ResetPasswordRequest(
                "tara.bell@institution.edu",
                LocalDate.of(2000, 1, 1),
                "sharma",
                "UpdatedPass2026!",
                "UpdatedPass2026!"
        );
        assertThatThrownBy(() -> authService.resetPassword(wrongDob))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        ResetPasswordRequest wrongAns = new ResetPasswordRequest(
                "tara.bell@institution.edu",
                LocalDate.of(2003, 9, 21),
                "WrongAnswer",
                "UpdatedPass2026!",
                "UpdatedPass2026!"
        );
        assertThatThrownBy(() -> authService.resetPassword(wrongAns))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        ResetPasswordRequest validReset = new ResetPasswordRequest(
                "tara.bell@institution.edu",
                LocalDate.of(2003, 9, 21),
                "  SHARMA ",
                "UpdatedPass2026!",
                "UpdatedPass2026!"
        );
        authService.resetPassword(validReset);

        User loggedIn = authService.verifyUserCredentials(new LoginRequest("tara.bell@institution.edu", "UpdatedPass2026!"));
        assertThat(loggedIn.getEmail()).isEqualTo("tara.bell@institution.edu");

        assertThatThrownBy(() -> authService.verifyUserCredentials(new LoginRequest("tara.bell@institution.edu", "InitialPass2026!")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    @DisplayName("Admin user creation stores optional DOB & hashed security answer")
    void testAdminCreateUserStoresDobAndSecurityQuestion() {
        User adminUser = new User();
        adminUser.setUserReference("ADM-TEST-001");
        adminUser.setName("Admin Tester");
        adminUser.setRole(RoleType.SUPER_ADMIN);

        RegisterRequest createReq = new RegisterRequest();
        createReq.setName("Dr. Kavita Rao");
        createReq.setEmail("kavita.rao@institution.edu");
        createReq.setRole(RoleType.FACULTY);
        createReq.setDepartmentId(savedDepartment.getId());
        createReq.setInstitutionalId("FAC-2026-09");
        createReq.setDateOfBirth(LocalDate.of(1985, 4, 12));
        createReq.setSecurityQuestion("What city were you born in?");
        createReq.setSecurityAnswer("Pune");

        UserResponse created = authService.createUser(createReq, adminUser);
        assertThat(created.getStatus()).isEqualTo(AuthService.STATUS_ACTIVE);
        assertThat(created.getDateOfBirth()).isEqualTo(LocalDate.of(1985, 4, 12));
        assertThat(created.getSecurityQuestion()).isEqualTo("What city were you born in?");
        assertThat(created.getTemporaryPassword()).isNotBlank();

        User saved = userRepository.findById(created.getId()).orElseThrow();
        assertThat(passwordEncoder.matches("pune", saved.getSecurityAnswerHash())).isTrue();
    }
}
