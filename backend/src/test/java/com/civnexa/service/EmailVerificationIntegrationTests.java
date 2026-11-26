package com.civnexa.service;

import com.civnexa.dto.AccountDecisionRequest;
import com.civnexa.dto.LoginRequest;
import com.civnexa.dto.RegisterRequest;
import com.civnexa.dto.ResendVerificationRequest;
import com.civnexa.dto.UserResponse;
import com.civnexa.dto.VerifyEmailRequest;
import com.civnexa.entity.EmailVerification;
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

import java.time.Instant;
import java.time.temporal.ChronoUnit;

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
        authService.setOtpHmacSecret("civnexa_test_isolated_otp_hmac_secret_key_at_least_256_bits_for_testing");
        authService.setJwtSecret("civnexa_test_isolated_secret_key_at_least_256_bits_long_for_test_environment_2026");
    }

    @Test
    @DisplayName("Student registration creates PENDING_VERIFICATION user and dispatches 6-digit OTP challenge")
    void testRegistrationCreatesVerificationChallenge() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Maya Lin");
        req.setEmail("maya.lin@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-001");
        req.setDepartmentId(savedDepartment.getId());

        UserResponse res = authService.registerStudent(req);
        assertThat(res.getStatus()).isEqualTo(AuthService.STATUS_PENDING_VERIFICATION);

        EmailVerification verification = emailVerificationRepository
                .findTopByEmailOrderByCreatedAtDesc("maya.lin@institution.edu")
                .orElse(null);

        assertThat(verification).isNotNull();
        assertThat(verification.getAttempts()).isEqualTo(0);
        assertThat(verification.getMaxAttempts()).isEqualTo(5);
        assertThat(verification.getExpiresAt()).isAfter(Instant.now());
        assertThat(verification.getVerifiedAt()).isNull();
    }

    @Test
    @DisplayName("Email verification succeeds with correct OTP and transitions user to PENDING_APPROVAL")
    void testSuccessfulEmailVerification() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Julian Vance");
        req.setEmail("julian.vance@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-002");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        // Manually create a known OTP for test determinism
        String testOtp = "123456";
        String testHash = authService.computeOtpHmac(testOtp, "julian.vance@institution.edu");

        EmailVerification customVerif = new EmailVerification(
                "julian.vance@institution.edu",
                testHash,
                Instant.now().plus(10, ChronoUnit.MINUTES),
                Instant.now().plus(60, ChronoUnit.SECONDS)
        );
        emailVerificationRepository.saveAndFlush(customVerif);

        VerifyEmailRequest verifyReq = new VerifyEmailRequest("julian.vance@institution.edu", testOtp);
        UserResponse response = authService.verifyEmail(verifyReq);

        assertThat(response.getStatus()).isEqualTo(AuthService.STATUS_PENDING_APPROVAL);

        User updatedUser = userRepository.findByEmailIgnoreCase("julian.vance@institution.edu").orElseThrow();
        assertThat(updatedUser.getStatus()).isEqualTo(AuthService.STATUS_PENDING_APPROVAL);
    }

    @Test
    @DisplayName("Email verification fails on incorrect OTP and increments attempt count")
    void testIncorrectOtpIncrementsAttempts() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Zara Taylor");
        req.setEmail("zara.taylor@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-003");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        VerifyEmailRequest badReq = new VerifyEmailRequest("zara.taylor@institution.edu", "999999");

        assertThatThrownBy(() -> authService.verifyEmail(badReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getMessage()).contains("Invalid verification code");
                });

        EmailVerification verification = emailVerificationRepository
                .findTopByEmailOrderByCreatedAtDesc("zara.taylor@institution.edu")
                .orElseThrow();
        assertThat(verification.getAttempts()).isEqualTo(1);
    }

    @Test
    @DisplayName("Resend verification throttles requests during 60-second cooldown window")
    void testResendThrottlingDuringCooldown() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Devon Scott");
        req.setEmail("devon.scott@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-004");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        ResendVerificationRequest resendReq = new ResendVerificationRequest("devon.scott@institution.edu");

        // First immediate resend attempt should be blocked by 60s cooldown
        assertThatThrownBy(() -> authService.resendVerification(resendReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getMessage()).contains("Please wait");
                });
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

        authService.registerStudent(req);

        User user = userRepository.findByEmailIgnoreCase("elena.rostova@institution.edu").orElseThrow();
        user.setStatus(AuthService.STATUS_PENDING_APPROVAL);
        userRepository.saveAndFlush(user);

        // Before approval: login must fail
        LoginRequest loginReq = new LoginRequest("elena.rostova@institution.edu", "SecurePass2026!");
        assertThatThrownBy(() -> authService.verifyUserCredentials(loginReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Admin approves registration
        User adminUser = new User();
        adminUser.setUserReference("ADM-TEST-001");
        adminUser.setName("Admin Tester");
        adminUser.setRole(RoleType.SUPER_ADMIN);

        UserResponse approvedResponse = authService.approveRegistration(user.getId(), adminUser);
        assertThat(approvedResponse.getStatus()).isEqualTo(AuthService.STATUS_ACTIVE);

        // After approval: login succeeds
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
    @DisplayName("Email verification rejects expired OTP code")
    void testExpiredOtpRejection() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Tara Bell");
        req.setEmail("tara.bell@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-007");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        String testOtp = "654321";
        String testHash = authService.computeOtpHmac(testOtp, "tara.bell@institution.edu");

        // Expired in past
        EmailVerification expired = new EmailVerification(
                "tara.bell@institution.edu",
                testHash,
                Instant.now().minus(5, ChronoUnit.MINUTES),
                Instant.now().minus(10, ChronoUnit.MINUTES)
        );
        emailVerificationRepository.saveAndFlush(expired);

        VerifyEmailRequest verifyReq = new VerifyEmailRequest("tara.bell@institution.edu", testOtp);
        assertThatThrownBy(() -> authService.verifyEmail(verifyReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getMessage()).contains("expired");
                });
    }

    @Test
    @DisplayName("Email verification rejects reused OTP token")
    void testReusedOtpRejection() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Leo Chen");
        req.setEmail("leo.chen@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-008");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        String testOtp = "112233";
        String testHash = authService.computeOtpHmac(testOtp, "leo.chen@institution.edu");

        EmailVerification alreadyUsed = new EmailVerification(
                "leo.chen@institution.edu",
                testHash,
                Instant.now().plus(10, ChronoUnit.MINUTES),
                Instant.now().plus(60, ChronoUnit.SECONDS)
        );
        alreadyUsed.setVerifiedAt(Instant.now());
        emailVerificationRepository.saveAndFlush(alreadyUsed);

        VerifyEmailRequest verifyReq = new VerifyEmailRequest("leo.chen@institution.edu", testOtp);
        assertThatThrownBy(() -> authService.verifyEmail(verifyReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getMessage()).contains("already been used");
                });
    }

    @Test
    @DisplayName("Email verification enforces 5-attempt maximum lockout threshold")
    void testMaxAttemptsLockout() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Siddharth Rao");
        req.setEmail("siddharth.rao@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-009");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        String testOtp = "778899";
        String testHash = authService.computeOtpHmac(testOtp, "siddharth.rao@institution.edu");

        EmailVerification maxedOut = new EmailVerification(
                "siddharth.rao@institution.edu",
                testHash,
                Instant.now().plus(10, ChronoUnit.MINUTES),
                Instant.now().plus(60, ChronoUnit.SECONDS)
        );
        maxedOut.setAttempts(5);
        emailVerificationRepository.saveAndFlush(maxedOut);

        VerifyEmailRequest verifyReq = new VerifyEmailRequest("siddharth.rao@institution.edu", testOtp);
        assertThatThrownBy(() -> authService.verifyEmail(verifyReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getMessage()).contains("Maximum verification attempts exceeded");
                });
    }

    @Test
    @DisplayName("HMAC secret missing or insufficient length throws IllegalStateException")
    void testMissingOrWeakHmacSecretFails() {
        AuthService brokenService = new AuthService(
                userRepository,
                departmentRepository,
                passwordEncoder,
                emailVerificationRepository,
                emailService,
                auditService
        );
        brokenService.setOtpHmacSecret("too-short");

        assertThatThrownBy(() -> brokenService.computeOtpHmac("123456", "test@civnexa.edu"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CIVNEXA_OTP_HMAC_SECRET");
    }

    @Test
    @DisplayName("HMAC secret matching JWT signing secret is rejected as security violation")
    void testHmacSecretMatchesJwtSecretViolation() {
        AuthService violatedService = new AuthService(
                userRepository,
                departmentRepository,
                passwordEncoder,
                emailVerificationRepository,
                emailService,
                auditService
        );
        String sharedKey = "shared_key_value_that_is_at_least_32_characters_long_for_security";
        violatedService.setOtpHmacSecret(sharedKey);
        violatedService.setJwtSecret(sharedKey);

        assertThatThrownBy(() -> violatedService.computeOtpHmac("123456", "test@civnexa.edu"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must not share the same secret");
    }

    @Test
    @DisplayName("Resend verification generates new OTP and invalidates previous OTP")
    void testResendInvalidatesPreviousOtp() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Kiran Patel");
        req.setEmail("kiran.patel@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-010");
        req.setDepartmentId(savedDepartment.getId());

        authService.registerStudent(req);

        // Manually create initial OTP
        String initialOtp = "111111";
        String initialHash = authService.computeOtpHmac(initialOtp, "kiran.patel@institution.edu");
        EmailVerification initialVerif = new EmailVerification(
                "kiran.patel@institution.edu",
                initialHash,
                Instant.now().plus(10, ChronoUnit.MINUTES),
                Instant.now().minus(1, ChronoUnit.SECONDS) // cooldown expired
        );
        emailVerificationRepository.saveAndFlush(initialVerif);

        // Call resend verification
        ResendVerificationRequest resendReq = new ResendVerificationRequest("kiran.patel@institution.edu");
        authService.resendVerification(resendReq);

        // Fetch latest verification challenge
        EmailVerification newVerif = emailVerificationRepository
                .findTopByEmailOrderByCreatedAtDesc("kiran.patel@institution.edu")
                .orElseThrow();
        assertThat(newVerif.getId()).isNotEqualTo(initialVerif.getId());

        // Attempting to verify with old OTP must fail
        VerifyEmailRequest oldOtpReq = new VerifyEmailRequest("kiran.patel@institution.edu", initialOtp);
        assertThatThrownBy(() -> authService.verifyEmail(oldOtpReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getMessage()).contains("Invalid verification code");
                });
    }

    @Test
    @DisplayName("Registration captures email delivery failure gracefully without failing student record")
    void testRegistrationCapturesDeliveryFailure() {
        EmailService failingEmailService = org.mockito.Mockito.mock(EmailService.class);
        org.mockito.Mockito.when(failingEmailService.sendVerificationOtp(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(com.civnexa.dto.EmailDeliveryResult.failed("Connection to SMTP host failed (Connection refused)"));

        AuthService serviceWithFailingMail = new AuthService(
                userRepository,
                departmentRepository,
                passwordEncoder,
                emailVerificationRepository,
                failingEmailService,
                auditService
        );
        serviceWithFailingMail.setOtpHmacSecret("civnexa_test_isolated_otp_hmac_secret_key_at_least_256_bits_for_testing");
        serviceWithFailingMail.setJwtSecret("civnexa_test_isolated_secret_key_at_least_256_bits_long_for_test_environment_2026");

        RegisterRequest req = new RegisterRequest();
        req.setName("Nadia Vance");
        req.setEmail("nadia.vance@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-011");
        req.setDepartmentId(savedDepartment.getId());

        UserResponse res = serviceWithFailingMail.registerStudent(req);

        // User record is created in PENDING_VERIFICATION state
        assertThat(res.getStatus()).isEqualTo(AuthService.STATUS_PENDING_VERIFICATION);
        // Delivery status reflects failure with sanitized diagnostic
        assertThat(res.getEmailDeliveryStatus()).isEqualTo("FAILED");
        assertThat(res.getEmailDeliveryMessage()).contains("Connection to SMTP host failed");
    }

    @Test
    @DisplayName("Resend throws SERVICE_UNAVAILABLE when email dispatch fails")
    void testResendThrowsServiceUnavailableWhenMailFails() {
        EmailService failingEmailService = org.mockito.Mockito.mock(EmailService.class);
        org.mockito.Mockito.when(failingEmailService.sendVerificationOtp(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(com.civnexa.dto.EmailDeliveryResult.failed("SMTP server unreachable"));

        AuthService serviceWithFailingMail = new AuthService(
                userRepository,
                departmentRepository,
                passwordEncoder,
                emailVerificationRepository,
                failingEmailService,
                auditService
        );
        serviceWithFailingMail.setOtpHmacSecret("civnexa_test_isolated_otp_hmac_secret_key_at_least_256_bits_for_testing");
        serviceWithFailingMail.setJwtSecret("civnexa_test_isolated_secret_key_at_least_256_bits_long_for_test_environment_2026");

        RegisterRequest req = new RegisterRequest();
        req.setName("Oscar Wilde");
        req.setEmail("oscar.wilde@institution.edu");
        req.setPassword("SecurePass2026!");
        req.setRollNumber("ROLL-VERIF-012");
        req.setDepartmentId(savedDepartment.getId());

        serviceWithFailingMail.registerStudent(req);

        // Reset cooldown so resend is immediately permitted
        EmailVerification verif = emailVerificationRepository
                .findTopByEmailOrderByCreatedAtDesc("oscar.wilde@institution.edu")
                .orElseThrow();
        verif.setResendAvailableAt(Instant.now().minus(5, ChronoUnit.SECONDS));
        emailVerificationRepository.saveAndFlush(verif);

        ResendVerificationRequest resendReq = new ResendVerificationRequest("oscar.wilde@institution.edu");
        assertThatThrownBy(() -> serviceWithFailingMail.resendVerification(resendReq))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(apiEx.getMessage()).contains("Failed to dispatch verification email");
                });
    }

    @Test
    @DisplayName("Email message contains institutional branding and clear instructions")
    void testEmailMessageContentAndBranding() {
        org.springframework.mail.javamail.JavaMailSender mockMailSender = org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
        EmailService localEmailService = new EmailService(mockMailSender);
        localEmailService.setMailEnabled(true);
        localEmailService.setFromEmail("no-reply@civnexa.edu");

        org.mockito.ArgumentCaptor<org.springframework.mail.SimpleMailMessage> messageCaptor =
                org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);

        com.civnexa.dto.EmailDeliveryResult result = localEmailService.sendVerificationOtp("student@civnexa.edu", "654321");

        assertThat(result.isDelivered()).isTrue();
        assertThat(result.getStatus()).isEqualTo("DELIVERED");

        org.mockito.Mockito.verify(mockMailSender).send(messageCaptor.capture());
        org.springframework.mail.SimpleMailMessage sentMessage = messageCaptor.getValue();

        assertThat(sentMessage.getFrom()).isEqualTo("no-reply@civnexa.edu");
        assertThat(sentMessage.getTo()).containsExactly("student@civnexa.edu");
        assertThat(sentMessage.getSubject()).isEqualTo("CIVNEXA — Institutional Email Verification Code");
        assertThat(sentMessage.getText()).contains("Welcome to CIVNEXA");
        assertThat(sentMessage.getText()).contains("654321");
        assertThat(sentMessage.getText()).contains("expire in 10 minutes");
        assertThat(sentMessage.getText()).contains("CIVNEXA Campus Safety & Conduct Administration");
    }
}
