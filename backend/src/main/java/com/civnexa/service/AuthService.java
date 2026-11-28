package com.civnexa.service;

import com.civnexa.dto.AccountDecisionRequest;
import com.civnexa.dto.AuthResponse;
import com.civnexa.dto.ChangePasswordRequest;
import com.civnexa.dto.EmailDeliveryResult;
import com.civnexa.dto.ForgotPasswordRequest;
import com.civnexa.dto.LoginRequest;
import com.civnexa.dto.RegisterRequest;
import com.civnexa.dto.ResendVerificationRequest;
import com.civnexa.dto.ResetPasswordRequest;
import com.civnexa.dto.UserResponse;
import com.civnexa.dto.VerifyEmailRequest;
import com.civnexa.entity.Department;
import com.civnexa.entity.EmailVerification;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.EmailVerificationRepository;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.PasswordValidator;
import com.civnexa.security.jwt.JwtTokenProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    // Standard generic message for all external authentication failures
    public static final String GENERIC_AUTH_FAILURE_MESSAGE = "Invalid email or password";

    // Standard user account lifecycle statuses
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_PENDING_VERIFICATION = "PENDING_VERIFICATION";
    public static final String STATUS_PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String STATUS_INACTIVE = "INACTIVE";
    public static final String STATUS_SUSPENDED = "SUSPENDED";

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationRepository emailVerificationRepository;
    private final EmailService emailService;
    private final AuditService auditService;
    private JwtTokenProvider jwtTokenProvider;

    @Autowired(required = false)
    private com.civnexa.repository.CaseRecordRepository caseRepository;

    @Autowired(required = false)
    private com.civnexa.repository.EvidenceItemRepository evidenceRepository;

    @Autowired(required = false)
    private com.civnexa.repository.HearingRepository hearingRepository;

    @Autowired(required = false)
    private com.civnexa.repository.CounselingReferralRepository referralRepository;

    @Autowired(required = false)
    private com.civnexa.repository.AppealRecordRepository appealRepository;

    // Dynamically generated dummy hash guaranteeing exact work factor parity with the configured PasswordEncoder
    private final String dummyHash;

    @Value("${civnexa.otp.hmac-secret:civnexa_institutional_otp_hmac_secret_key_at_least_256_bits_for_sha256}")
    private String otpHmacSecret;

    @Value("${civnexa.jwt.secret:}")
    private String jwtSecret;

    @Autowired
    public AuthService(UserRepository userRepository,
                       DepartmentRepository departmentRepository,
                       PasswordEncoder passwordEncoder,
                       @Autowired(required = false) EmailVerificationRepository emailVerificationRepository,
                       @Autowired(required = false) EmailService emailService,
                       @Autowired(required = false) AuditService auditService,
                       @Autowired(required = false) JwtTokenProvider jwtTokenProvider) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailVerificationRepository = emailVerificationRepository;
        this.emailService = emailService;
        this.auditService = auditService;
        this.jwtTokenProvider = jwtTokenProvider;
        // Generate dummy hash using the configured encoder to match rounds and format identically
        this.dummyHash = passwordEncoder.encode("CivnexaTimingMitigationDummyPassword2026!");
    }

    public AuthService(UserRepository userRepository,
                       DepartmentRepository departmentRepository,
                       PasswordEncoder passwordEncoder,
                       EmailVerificationRepository emailVerificationRepository,
                       EmailService emailService,
                       AuditService auditService) {
        this(userRepository, departmentRepository, passwordEncoder, emailVerificationRepository, emailService, auditService, null);
    }

    /**
     * Backward-compatible constructor for unit tests.
     */
    public AuthService(UserRepository userRepository,
                       DepartmentRepository departmentRepository,
                       PasswordEncoder passwordEncoder) {
        this(userRepository, departmentRepository, passwordEncoder, null, null, null, null);
    }

    public void setJwtTokenProvider(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    public void setCaseRepository(com.civnexa.repository.CaseRecordRepository caseRepository) {
        this.caseRepository = caseRepository;
    }

    public void setEvidenceRepository(com.civnexa.repository.EvidenceItemRepository evidenceRepository) {
        this.evidenceRepository = evidenceRepository;
    }

    public void setHearingRepository(com.civnexa.repository.HearingRepository hearingRepository) {
        this.hearingRepository = hearingRepository;
    }

    public void setReferralRepository(com.civnexa.repository.CounselingReferralRepository referralRepository) {
        this.referralRepository = referralRepository;
    }

    public void setAppealRepository(com.civnexa.repository.AppealRecordRepository appealRepository) {
        this.appealRepository = appealRepository;
    }

    /**
     * Registers a student through the public registration interface.
     * Enforces that public self-registration can ONLY create STUDENT accounts.
     * Employs pre-persistence bounded retries for collision-free user references.
     * Newly registered accounts are assigned PENDING_VERIFICATION by default.
     * Generates a secure 6-digit OTP challenge for email verification.
     *
     * @param request The student registration payload
     * @return UserResponse containing safe user details without credentials
     */
    @Transactional
    public UserResponse registerStudent(RegisterRequest request) {
        if (request == null) {
            throw new ApiException("Registration request cannot be null", HttpStatus.BAD_REQUEST);
        }

        // 1. Validate mandatory input fields
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new ApiException("Name is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        String rawEmail = request.getEmail().trim();
        if (!rawEmail.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            throw new ApiException("Invalid institutional email format", HttpStatus.BAD_REQUEST);
        }

        // 2. Validate password complexity policy (including strict 72 UTF-8 byte BCrypt limit)
        PasswordValidator.validate(request.getPassword());

        // 3. Enforce public registration role restriction: STUDENT only
        if (request.getRole() != null && request.getRole() != RoleType.STUDENT) {
            log.warn("Blocked public self-registration attempt with privileged/non-student role: {}", request.getRole());
            throw new ApiException("Public self-registration is exclusively restricted to student accounts. " +
                    "Faculty, staff, and administrative roles must be provisioned through institutional administration.",
                    HttpStatus.BAD_REQUEST);
        }

        // 4. Normalize and pre-check email uniqueness (case-insensitive)
        String normalizedEmail = rawEmail.toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException("Email address is already registered", HttpStatus.CONFLICT);
        }

        // 5. Pre-check institutional ID / roll number: mandatory, format, and uniqueness
        String rawRoll = request.getRollNumber();
        if (rawRoll == null || rawRoll.trim().isEmpty()) {
            throw new ApiException("Institutional ID / roll number is required", HttpStatus.BAD_REQUEST);
        }
        String rollNumber = rawRoll.trim();
        if (rollNumber.length() < 3 || rollNumber.length() > 30) {
            throw new ApiException("Institutional ID / roll number must be between 3 and 30 characters", HttpStatus.BAD_REQUEST);
        }
        if (!rollNumber.matches("^[a-zA-Z0-9/_-]+$")) {
            throw new ApiException("Institutional ID / roll number contains invalid characters (only alphanumeric, hyphens, underscores, and slashes permitted)", HttpStatus.BAD_REQUEST);
        }
        if (userRepository.existsByRollNumberIgnoreCase(rollNumber)) {
            throw new ApiException("Institutional roll number is already registered", HttpStatus.CONFLICT);
        }

        // 6. Validate department reference: required, must exist, must be ACTIVE
        Department department = null;
        if (request.getDepartmentId() != null) {
            department = departmentRepository.findById(request.getDepartmentId())
                    .orElseThrow(() -> new ApiException("Department not found with ID: " + request.getDepartmentId(),
                            HttpStatus.BAD_REQUEST));
        } else if (request.getDepartment() != null && !request.getDepartment().trim().isEmpty()) {
            String deptName = request.getDepartment().trim();
            department = departmentRepository.findByNameIgnoreCase(deptName)
                    .or(() -> departmentRepository.findByCodeIgnoreCase(deptName))
                    .orElseThrow(() -> new ApiException("Department not found with name: " + deptName, HttpStatus.BAD_REQUEST));
        } else {
            throw new ApiException("Academic department is required", HttpStatus.BAD_REQUEST);
        }

        if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
            throw new ApiException("Selected department is inactive and not accepting registrations: " + department.getName(),
                    HttpStatus.BAD_REQUEST);
        }

        // 7. Validate Date of Birth and Security Question/Answer for OTP-free password recovery
        if (request.getDateOfBirth() == null) {
            throw new ApiException("Date of birth is required", HttpStatus.BAD_REQUEST);
        }
        if (!request.getDateOfBirth().isBefore(java.time.LocalDate.now())) {
            throw new ApiException("Date of birth must be in the past", HttpStatus.BAD_REQUEST);
        }
        if (request.getSecurityQuestion() == null || request.getSecurityQuestion().trim().isEmpty()) {
            throw new ApiException("Security question is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getSecurityAnswer() == null || request.getSecurityAnswer().trim().isEmpty()) {
            throw new ApiException("Security answer is required", HttpStatus.BAD_REQUEST);
        }

        // 8. Hash password and normalized security answer using BCryptPasswordEncoder
        String passwordHash = passwordEncoder.encode(request.getPassword());
        String securityAnswerHash = passwordEncoder.encode(request.getSecurityAnswer().trim().toLowerCase());

        // 9. Generate unique user reference with bounded pre-persistence collision retries
        String userReference = generateUniqueUserReference("STU");

        // 10. Construct User entity directly in PENDING_APPROVAL status (no email OTP required)
        User user = new User();
        user.setUserReference(userReference);
        user.setName(request.getName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordHash);
        user.setRole(RoleType.STUDENT);
        user.setDepartment(department);
        user.setStatus(STATUS_PENDING_APPROVAL);
        user.setDateOfBirth(request.getDateOfBirth());
        user.setSecurityQuestion(request.getSecurityQuestion().trim());
        user.setSecurityAnswerHash(securityAnswerHash);
        user.setRollNumber(rollNumber);
        user.setEnrollmentNumber(request.getEnrollmentNumber() != null ? request.getEnrollmentNumber().trim() : null);
        user.setCourse(request.getCourse() != null ? request.getCourse().trim() : null);
        user.setSemester(request.getSemester() != null ? request.getSemester().trim() : null);
        user.setSection(request.getSection() != null ? request.getSection().trim() : null);
        user.setPhone(request.getPhone() != null && !request.getPhone().trim().isEmpty() ? request.getPhone().trim() : null);

        // 11. Persist entity, disambiguating any concurrent constraint collisions
        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
            log.info("Student registered successfully with status {}: userRef={}, email={}",
                    STATUS_PENDING_APPROVAL, userReference, maskEmail(normalizedEmail));
        } catch (DataIntegrityViolationException ex) {
            String msg = (ex.getMessage() + (ex.getCause() != null ? " " + ex.getCause().getMessage() : "")).toLowerCase();
            log.warn("Database constraint collision during registration for email={}: {}", maskEmail(normalizedEmail), msg);

            if (msg.contains("idx_user_ref") || msg.contains("user_reference")) {
                throw new ApiException("Institutional user reference collision occurred. Please retry registration.", HttpStatus.CONFLICT);
            } else if (msg.contains("idx_user_email") || msg.contains("email")) {
                throw new ApiException("Email address is already registered", HttpStatus.CONFLICT);
            } else if (msg.contains("idx_user_roll") || msg.contains("roll_number") || msg.contains("roll")) {
                throw new ApiException("Roll number is already registered", HttpStatus.CONFLICT);
            }
            throw new ApiException("A registration conflict occurred with existing user records", HttpStatus.CONFLICT);
        }

        if (auditService != null) {
            auditService.recordEvent("USER_REGISTER", "USER", userReference, null,
                    "Student self-registered with status PENDING_APPROVAL");
        }

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Verifies the student's email using the 6-digit OTP code.
     * Transitions user from PENDING_VERIFICATION to PENDING_APPROVAL.
     *
     * @param request Verification payload containing email and 6-digit OTP
     * @return UserResponse updated with PENDING_APPROVAL status
     */
    @Transactional
    public UserResponse verifyEmail(VerifyEmailRequest request) {
        if (request == null) {
            throw new ApiException("Verification request cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getOtp() == null || !request.getOtp().trim().matches("^[0-9]{6}$")) {
            throw new ApiException("Verification code must be exactly 6 numeric digits", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCaseWithDepartment(normalizedEmail)
                .or(() -> userRepository.findByEmailIgnoreCase(normalizedEmail))
                .orElseThrow(() -> new ApiException("No account found with this email address", HttpStatus.NOT_FOUND));

        if (STATUS_PENDING_APPROVAL.equalsIgnoreCase(user.getStatus()) || STATUS_ACTIVE.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Email has already been verified for this account", HttpStatus.CONFLICT);
        }

        if (!STATUS_PENDING_VERIFICATION.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Account is not in a state awaiting email verification", HttpStatus.BAD_REQUEST);
        }

        if (emailVerificationRepository == null) {
            // Test mode fallback
            user.setStatus(STATUS_PENDING_APPROVAL);
            user = userRepository.saveAndFlush(user);
            return UserResponse.fromEntity(user);
        }

        EmailVerification verification = emailVerificationRepository.findTopByEmailOrderByCreatedAtDescIdDesc(normalizedEmail)
                .orElseThrow(() -> new ApiException("No active verification code found for this email. Please request a new code.",
                        HttpStatus.BAD_REQUEST));

        if (verification.getVerifiedAt() != null) {
            throw new ApiException("This verification code has already been used", HttpStatus.CONFLICT);
        }

        if (Instant.now().isAfter(verification.getExpiresAt())) {
            throw new ApiException("Verification code has expired. Please request a new code.", HttpStatus.BAD_REQUEST);
        }

        if (verification.getAttempts() >= verification.getMaxAttempts()) {
            throw new ApiException("Maximum verification attempts exceeded. Please request a new verification code.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        // Record verification attempt
        verification.setAttempts(verification.getAttempts() + 1);
        emailVerificationRepository.saveAndFlush(verification);

        // Keyed HMAC-SHA256 constant-time comparison
        String computedHash = computeOtpHmac(request.getOtp().trim(), normalizedEmail);
        boolean matches = MessageDigest.isEqual(
                computedHash.getBytes(StandardCharsets.UTF_8),
                verification.getOtpHash().getBytes(StandardCharsets.UTF_8)
        );

        if (!matches) {
            int remaining = verification.getMaxAttempts() - verification.getAttempts();
            if (remaining <= 0) {
                throw new ApiException("Invalid verification code. Maximum attempts reached. Please request a new code.",
                        HttpStatus.BAD_REQUEST);
            }
            throw new ApiException("Invalid verification code. " + remaining + " attempts remaining.", HttpStatus.BAD_REQUEST);
        }

        // Verification successful
        verification.setVerifiedAt(Instant.now());
        emailVerificationRepository.saveAndFlush(verification);

        user.setStatus(STATUS_PENDING_APPROVAL);
        User updatedUser = userRepository.saveAndFlush(user);

        log.info("Email verified successfully for student userRef={}: transitioned to {}",
                user.getUserReference(), STATUS_PENDING_APPROVAL);

        if (auditService != null) {
            auditService.recordEvent("EMAIL_VERIFIED", "USER", user.getUserReference(), user,
                    "Student email verified; status transitioned to PENDING_APPROVAL");
        }

        return UserResponse.fromEntity(updatedUser);
    }

    /**
     * Resends a fresh 6-digit verification OTP challenge, respecting a 60-second cooldown window.
     *
     * @param request Resend payload with email
     */
    @Transactional
    public void resendVerification(ResendVerificationRequest request) {
        if (request == null || request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCaseWithDepartment(normalizedEmail)
                .or(() -> userRepository.findByEmailIgnoreCase(normalizedEmail))
                .orElseThrow(() -> new ApiException("No account found with this email address", HttpStatus.NOT_FOUND));

        if (!STATUS_PENDING_VERIFICATION.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Account is not awaiting email verification", HttpStatus.BAD_REQUEST);
        }

        if (emailVerificationRepository != null) {
            Optional<EmailVerification> latestOpt = emailVerificationRepository.findTopByEmailOrderByCreatedAtDescIdDesc(normalizedEmail);
            if (latestOpt.isPresent()) {
                EmailVerification latest = latestOpt.get();
                if (Instant.now().isBefore(latest.getResendAvailableAt())) {
                    long secondsLeft = Duration.between(Instant.now(), latest.getResendAvailableAt()).getSeconds() + 1;
                    throw new ApiException("Please wait " + secondsLeft + " seconds before requesting a new code",
                            HttpStatus.TOO_MANY_REQUESTS);
                }
            }
        }

        EmailDeliveryResult deliveryResult = dispatchNewVerificationOtp(normalizedEmail);
        if (!deliveryResult.isDelivered() && deliveryResult.isMailEnabled()) {
            throw new ApiException("Failed to dispatch verification email: " + deliveryResult.getMessage()
                    + ". Please ensure SMTP server is running or check configuration.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        log.info("Resent email verification challenge to email={}", maskEmail(normalizedEmail));
    }

    /**
     * Internal helper to generate and persist a fresh hashed OTP challenge and dispatch email.
     */
    private EmailDeliveryResult dispatchNewVerificationOtp(String email) {
        String otp = generateOtp();
        String otpHash = computeOtpHmac(otp, email);

        Instant expiresAt = Instant.now().plus(10, ChronoUnit.MINUTES);
        Instant resendAvailableAt = Instant.now().plus(60, ChronoUnit.SECONDS);

        if (emailVerificationRepository != null) {
            EmailVerification verification = new EmailVerification(email, otpHash, expiresAt, resendAvailableAt);
            emailVerificationRepository.saveAndFlush(verification);
        }

        if (emailService != null) {
            return emailService.sendVerificationOtp(email, otp);
        }
        return EmailDeliveryResult.disabled();
    }

    /**
     * Generates a cryptographically random 6-digit numeric OTP string.
     */
    public static String generateOtp() {
        int code = SECURE_RANDOM.nextInt(900000) + 100000;
        return String.valueOf(code);
    }

    /**
     * Computes keyed HMAC-SHA256 digest using configured CIVNEXA_OTP_HMAC_SECRET.
     * Enforces that the secret is distinct from the JWT secret and meets 256-bit strength.
     */
    public String computeOtpHmac(String otp, String email) {
        validateOtpHmacSecret();
        return computeOtpHmacWithSecret(otp, email, this.otpHmacSecret);
    }

    public static String computeOtpHmacWithSecret(String otp, String email, String secret) {
        if (secret == null || secret.trim().length() < 32) {
            throw new IllegalStateException("CIVNEXA_OTP_HMAC_SECRET is missing or does not meet the minimum 256-bit requirement.");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(secret.trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(secretKey);
            String payload = email.trim().toLowerCase() + ":" + otp.trim();
            byte[] hmacBytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hmacBytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("HMAC-SHA256 computation failed", e);
        }
    }

    public void validateOtpHmacSecret() {
        if (otpHmacSecret == null || otpHmacSecret.trim().length() < 32) {
            throw new IllegalStateException("CIVNEXA_OTP_HMAC_SECRET must be configured and at least 32 characters long.");
        }
        if (jwtSecret != null && !jwtSecret.trim().isEmpty() && otpHmacSecret.trim().equals(jwtSecret.trim())) {
            throw new IllegalStateException("Security Violation: CIVNEXA_OTP_HMAC_SECRET must not share the same secret as JWT token signing.");
        }
    }

    public String hashOtp(String otp, String email) {
        return computeOtpHmac(otp, email);
    }

    public void setOtpHmacSecret(String otpHmacSecret) {
        this.otpHmacSecret = otpHmacSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    /**
     * Lists accounts pending institutional review (PENDING_APPROVAL status).
     */
    @Transactional(readOnly = true)
    public Page<UserResponse> getPendingRegistrations(Pageable pageable) {
        return userRepository.findByStatus(STATUS_PENDING_APPROVAL, pageable)
                .map(UserResponse::fromEntity);
    }

    /**
     * Approves a verified registration, transitioning the account to ACTIVE status.
     */
    @Transactional
    public UserResponse approveRegistration(Long userId, User actor) {
        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found with ID: " + userId, HttpStatus.NOT_FOUND));

        if (STATUS_ACTIVE.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Account is already active", HttpStatus.BAD_REQUEST);
        }

        user.setStatus(STATUS_ACTIVE);
        User savedUser = userRepository.saveAndFlush(user);

        if (emailService != null) {
            emailService.sendAccountApprovedNotification(savedUser.getEmail(), savedUser.getName());
        }

        if (auditService != null) {
            auditService.recordEvent("USER_APPROVED", "USER", user.getUserReference(), actor,
                    "Institutional registration approved; account activated");
        }

        log.info("Account approved for userRef={} by actor={}", user.getUserReference(),
                actor != null ? actor.getUserReference() : "SYSTEM");

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Rejects an account registration, transitioning the account to INACTIVE status.
     */
    @Transactional
    public UserResponse rejectRegistration(Long userId, AccountDecisionRequest decision, User actor) {
        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found with ID: " + userId, HttpStatus.NOT_FOUND));

        String reason = decision != null ? decision.getReason() : "Roster verification could not be confirmed";

        user.setStatus(STATUS_INACTIVE);
        User savedUser = userRepository.saveAndFlush(user);

        if (emailService != null) {
            emailService.sendAccountRejectedNotification(savedUser.getEmail(), savedUser.getName(), reason);
        }

        if (auditService != null) {
            auditService.recordEvent("USER_REJECTED", "USER", user.getUserReference(), actor,
                    "Institutional registration rejected: " + reason);
        }

        log.info("Account rejected for userRef={} by actor={}: reason={}", user.getUserReference(),
                actor != null ? actor.getUserReference() : "SYSTEM", reason);

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Suspends an active user account.
     */
    @Transactional
    public UserResponse suspendUser(Long userId, AccountDecisionRequest decision, User actor) {
        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found with ID: " + userId, HttpStatus.NOT_FOUND));

        if (user.getRole() == RoleType.SUPER_ADMIN) {
            throw new ApiException("Super Administrator accounts cannot be suspended", HttpStatus.FORBIDDEN);
        }
        if (actor != null && user.getId().equals(actor.getId())) {
            throw new ApiException("Users cannot suspend their own account", HttpStatus.FORBIDDEN);
        }

        String reason = decision != null && decision.getReason() != null ? decision.getReason() : "Administrative action";

        user.setStatus(STATUS_SUSPENDED);
        User savedUser = userRepository.saveAndFlush(user);

        if (auditService != null) {
            auditService.recordEvent("USER_SUSPENDED", "USER", user.getUserReference(), actor,
                    "User account suspended: " + reason);
        }

        log.info("Account suspended for userRef={} by actor={}: reason={}", user.getUserReference(),
                actor != null ? actor.getUserReference() : "SYSTEM", reason);

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Activates or reinstates a suspended/inactive user account.
     */
    @Transactional
    public UserResponse activateUser(Long userId, User actor) {
        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found with ID: " + userId, HttpStatus.NOT_FOUND));

        user.setStatus(STATUS_ACTIVE);
        User savedUser = userRepository.saveAndFlush(user);

        if (auditService != null) {
            auditService.recordEvent("USER_ACTIVATED", "USER", user.getUserReference(), actor,
                    "User account activated/reinstated");
        }

        log.info("Account activated for userRef={} by actor={}", user.getUserReference(),
                actor != null ? actor.getUserReference() : "SYSTEM");

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Verifies user credentials for login without generating tokens (used in BE-1.3-B).
     *
     * @param request Login credentials (email and password)
     * @return Safe UserResponse if credentials are valid and account is active
     */
    @Transactional(readOnly = true)
    public UserResponse verifyCredentials(LoginRequest request) {
        User user = verifyUserCredentials(request);
        return UserResponse.fromEntity(user);
    }

    /**
     * Verifies login credentials and returns the active User entity.
     * All authentication failures return a uniform generic message ("Invalid email or password")
     * with HTTP 401 Unauthorized to prevent account enumeration, status exposure, or timing discrepancies.
     *
     * @param request Login credentials (email and password)
     * @return User entity if credentials match and account is active
     */
    @Transactional(readOnly = true)
    public User verifyUserCredentials(LoginRequest request) {
        if (request == null) {
            throw new ApiException("Login request cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getPassword() == null || request.getPassword().isEmpty()) {
            throw new ApiException("Password is required", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase();

        // Safe defense against over-limit passwords during login: reject without crashing or truncation
        byte[] passwordBytes = request.getPassword().getBytes(StandardCharsets.UTF_8);
        if (passwordBytes.length > PasswordValidator.MAX_UTF8_BYTES) {
            log.debug("Authentication failed: password input exceeds maximum length for user [{}]", maskEmail(normalizedEmail));
            passwordEncoder.matches("dummy", dummyHash);
            throw new ApiException(GENERIC_AUTH_FAILURE_MESSAGE, HttpStatus.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepository.findByEmailIgnoreCaseWithDepartment(normalizedEmail);
        if (userOpt.isEmpty()) {
            userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        }

        // Timing-discrepancy mitigation when account does not exist
        if (userOpt.isEmpty()) {
            log.debug("Authentication failed: account not found for user [{}]", maskEmail(normalizedEmail));
            passwordEncoder.matches(request.getPassword(), dummyHash);
            throw new ApiException(GENERIC_AUTH_FAILURE_MESSAGE, HttpStatus.UNAUTHORIZED);
        }

        User user = userOpt.get();

        // Perform BCrypt password verification unconditionally across all account statuses
        // (ACTIVE, PENDING_VERIFICATION, PENDING_APPROVAL, INACTIVE, SUSPENDED all undergo BCrypt password verification)
        boolean passwordMatches = passwordEncoder.matches(request.getPassword(), user.getPasswordHash());
        boolean isActive = STATUS_ACTIVE.equalsIgnoreCase(user.getStatus());

        if (!passwordMatches || !isActive) {
            log.debug("Authentication failed for user [{}]", maskEmail(normalizedEmail));
            throw new ApiException(GENERIC_AUTH_FAILURE_MESSAGE, HttpStatus.UNAUTHORIZED);
        }

        log.debug("Credentials successfully verified for userRef={}", user.getUserReference());
        return user;
    }

    /**
     * Authenticates active users via email and password, returning an AuthResponse containing
     * the signed JWT access token, expiration, and user details with department eagerly mapped
     * within the transactional service boundary.
     *
     * @param request Login credentials (email and password)
     * @return AuthResponse with JWT and UserResponse DTO
     */
    @Transactional(readOnly = true)
    public AuthResponse authenticate(LoginRequest request) {
        return authenticate(request, this.jwtTokenProvider);
    }

    /**
     * Authenticates active users via email and password, returning an AuthResponse containing
     * the signed JWT access token, expiration, and user details with department eagerly mapped
     * within the transactional service boundary.
     *
     * @param request Login credentials (email and password)
     * @param tokenProvider Explicit or injected JwtTokenProvider
     * @return AuthResponse with JWT and UserResponse DTO
     */
    @Transactional(readOnly = true)
    public AuthResponse authenticate(LoginRequest request, JwtTokenProvider tokenProvider) {
        JwtTokenProvider effectiveProvider = tokenProvider != null ? tokenProvider : this.jwtTokenProvider;
        if (effectiveProvider == null) {
            throw new IllegalStateException("JwtTokenProvider is not configured for token issuance");
        }

        User user = verifyUserCredentials(request);
        String token = effectiveProvider.generateToken(user);
        long expiresInMs = effectiveProvider.getExpirationMs();

        UserResponse userResponse = UserResponse.fromEntity(user);
        return AuthResponse.of(token, expiresInMs, userResponse);
    }

    /**
     * Retrieves the profile of the current authenticated user by user reference or email,
     * ensuring department information is eagerly fetched and mapped inside a transactional boundary.
     *
     * @param identifier User reference or email address
     * @return UserResponse DTO
     */
    @Transactional(readOnly = true)
    public UserResponse getCurrentUserProfile(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException("Authentication required", HttpStatus.UNAUTHORIZED);
        }
        String trimmed = identifier.trim();
        User user = userRepository.findByUserReferenceWithDepartment(trimmed)
                .or(() -> userRepository.findByEmailIgnoreCaseWithDepartment(trimmed))
                .or(() -> userRepository.findByUserReference(trimmed))
                .or(() -> userRepository.findByEmailIgnoreCase(trimmed))
                .orElseThrow(() -> new ApiException("User not found", HttpStatus.UNAUTHORIZED));

        return UserResponse.fromEntity(user);
    }

    /**
     * Changes password for an authenticated user.
     * Validates current password, enforces institutional password complexity,
     * updates the BCrypt hash, clears passwordChangeRequired, and creates an audit log entry.
     *
     * @param userId The authenticated user's ID
     * @param request Current password, new password, and confirmation
     * @return Updated safe UserResponse
     */
    @Transactional
    public UserResponse changePassword(Long userId, ChangePasswordRequest request) {
        if (userId == null) {
            throw new ApiException("User ID is required", HttpStatus.BAD_REQUEST);
        }
        if (request == null) {
            throw new ApiException("Password change request cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (request.getCurrentPassword() == null || request.getCurrentPassword().isEmpty()) {
            throw new ApiException("Current password is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getNewPassword() == null || request.getNewPassword().isEmpty()) {
            throw new ApiException("New password is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getConfirmPassword() == null || request.getConfirmPassword().isEmpty()) {
            throw new ApiException("Password confirmation is required", HttpStatus.BAD_REQUEST);
        }
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new ApiException("New password and confirmation password do not match", HttpStatus.BAD_REQUEST);
        }

        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found", HttpStatus.NOT_FOUND));

        // 1. Verify current password
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new ApiException("Current password is incorrect", HttpStatus.BAD_REQUEST);
        }

        // 2. Prevent reusing the exact same password
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new ApiException("New password cannot be the same as the current password", HttpStatus.BAD_REQUEST);
        }

        // 3. Validate new password complexity against institutional policy
        PasswordValidator.validate(request.getNewPassword());

        // 4. Encode new password and update user
        String newPasswordHash = passwordEncoder.encode(request.getNewPassword());
        user.setPasswordHash(newPasswordHash);
        user.setPasswordChangeRequired(false);

        User savedUser = userRepository.saveAndFlush(user);

        // 5. Record security audit log
        if (auditService != null) {
            auditService.recordEvent("PASSWORD_CHANGED", "USER", savedUser.getUserReference(), savedUser,
                    "User password changed successfully; cleared passwordChangeRequired");
        }

        log.info("Password changed successfully for userRef={}", savedUser.getUserReference());

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Dispatches a 6-digit password recovery challenge to the user's verified email.
     * Prevents account enumeration by providing a consistent response even if email is unlisted.
     *
     * @param request The forgot password payload
     */
    /**
     * Retrieves the user's configured security question for DOB + Security Question password recovery.
     *
     * @param email Institutional email address
     * @return Map containing normalized email and securityQuestion
     */
    @Transactional(readOnly = true)
    public Map<String, String> getRecoveryQuestion(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ApiException("No institutional account found with this email address", HttpStatus.NOT_FOUND));

        if (STATUS_SUSPENDED.equalsIgnoreCase(user.getStatus()) || STATUS_INACTIVE.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Account is inactive or suspended. Please contact institutional administration.", HttpStatus.FORBIDDEN);
        }

        if (user.getDateOfBirth() == null
                || user.getSecurityQuestion() == null || user.getSecurityQuestion().trim().isEmpty()
                || user.getSecurityAnswerHash() == null || user.getSecurityAnswerHash().trim().isEmpty()) {
            throw new ApiException("Password recovery is not configured for this account. Please contact institutional administration.",
                    HttpStatus.BAD_REQUEST);
        }

        Map<String, String> resp = new LinkedHashMap<>();
        resp.put("email", user.getEmail());
        resp.put("securityQuestion", user.getSecurityQuestion());
        return resp;
    }

    /**
     * Initiates password recovery by verifying recovery setup (OTP-free).
     */
    @Transactional(readOnly = true)
    public Map<String, String> requestPasswordReset(ForgotPasswordRequest request) {
        if (request == null || request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        return getRecoveryQuestion(request.getEmail());
    }

    /**
     * Resets the user's password using Email + Date of Birth + Security Question Answer (no OTP required).
     *
     * @param request Password reset payload containing email, dateOfBirth, securityAnswer, newPassword
     * @return UserResponse of updated user
     */
    @Transactional
    public UserResponse resetPassword(ResetPasswordRequest request) {
        if (request == null) {
            throw new ApiException("Reset request cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getDateOfBirth() == null) {
            throw new ApiException("Date of birth is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getSecurityAnswer() == null || request.getSecurityAnswer().trim().isEmpty()) {
            throw new ApiException("Security answer is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getNewPassword() == null || request.getNewPassword().isEmpty()) {
            throw new ApiException("New password is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getConfirmPassword() != null && !request.getConfirmPassword().isBlank()
                && !request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new ApiException("New password and confirmation password do not match", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCaseWithDepartment(normalizedEmail)
                .or(() -> userRepository.findByEmailIgnoreCase(normalizedEmail))
                .orElseThrow(() -> new ApiException("No institutional account found with this email address", HttpStatus.NOT_FOUND));

        if (STATUS_SUSPENDED.equalsIgnoreCase(user.getStatus()) || STATUS_INACTIVE.equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Account is inactive or suspended. Please contact institutional administration.", HttpStatus.FORBIDDEN);
        }

        if (user.getDateOfBirth() == null || user.getSecurityAnswerHash() == null) {
            throw new ApiException("Password recovery is not configured for this account. Please contact institutional administration.",
                    HttpStatus.BAD_REQUEST);
        }

        boolean dobMatches = request.getDateOfBirth().equals(user.getDateOfBirth());
        String normalizedAnswer = request.getSecurityAnswer().trim().toLowerCase();
        boolean answerMatches = passwordEncoder.matches(normalizedAnswer, user.getSecurityAnswerHash());

        if (!dobMatches || !answerMatches) {
            log.warn("Password recovery verification failed for email={}", maskEmail(normalizedEmail));
            throw new ApiException("Date of birth or security answer does not match our records.", HttpStatus.BAD_REQUEST);
        }

        PasswordValidator.validate(request.getNewPassword());

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangeRequired(false);
        User savedUser = userRepository.saveAndFlush(user);

        if (auditService != null) {
            auditService.recordEvent("PASSWORD_RESET_COMPLETED", "USER", savedUser.getUserReference(), savedUser,
                    "Password reset completed via Date of Birth and Security Question verification");
        }

        log.info("Password successfully reset for userRef={}, email={}", savedUser.getUserReference(), maskEmail(normalizedEmail));
        return UserResponse.fromEntity(savedUser);
    }

    private String resolvePrefix(RoleType role) {
        if (role == null) return "USR";
        return switch (role) {
            case SUPER_ADMIN -> "ADM";
            case DEAN -> "DEN";
            case HOD -> "HOD";
            case FACULTY -> "FAC";
            case STAFF -> "STF";
            case COORDINATOR -> "CRD";
            case COMMITTEE_MEMBER -> "CMT";
            case STUDENT -> "STU";
        };
    }

    /**
     * Admin/Dean creates an active user directly.
     */
    @Transactional
    public UserResponse createUser(RegisterRequest request, User actor) {
        if (request == null) {
            throw new ApiException("User creation request cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new ApiException("Name is required", HttpStatus.BAD_REQUEST);
        }
        if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
            throw new ApiException("Email is required", HttpStatus.BAD_REQUEST);
        }
        String rawEmail = request.getEmail().trim();
        if (!rawEmail.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            throw new ApiException("Invalid email format", HttpStatus.BAD_REQUEST);
        }
        String password = request.getPassword();
        if (password == null || password.trim().isEmpty()) {
            password = generateTemporaryPassword();
        }
        PasswordValidator.validate(password);

        String normalizedEmail = rawEmail.toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException("Email address is already registered", HttpStatus.CONFLICT);
        }

        String rollNumber = null;
        if (request.getRollNumber() != null && !request.getRollNumber().trim().isEmpty()) {
            rollNumber = request.getRollNumber().trim();
            if (rollNumber.length() < 3 || rollNumber.length() > 30) {
                throw new ApiException("Institutional ID / roll number must be between 3 and 30 characters", HttpStatus.BAD_REQUEST);
            }
            if (!rollNumber.matches("^[a-zA-Z0-9/_-]+$")) {
                throw new ApiException("Institutional ID / roll number contains invalid characters (only alphanumeric, hyphens, underscores, and slashes permitted)", HttpStatus.BAD_REQUEST);
            }
            if (userRepository.existsByRollNumberIgnoreCase(rollNumber)) {
                throw new ApiException("Institutional roll number is already registered", HttpStatus.CONFLICT);
            }
        }

        Department department = null;
        if (request.getDepartmentId() != null) {
            department = departmentRepository.findById(request.getDepartmentId())
                    .orElseThrow(() -> new ApiException("Department not found with ID: " + request.getDepartmentId(), HttpStatus.BAD_REQUEST));
            if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
                throw new ApiException("Selected department is inactive: " + department.getName(), HttpStatus.BAD_REQUEST);
            }
        } else if (request.getDepartment() != null && !request.getDepartment().trim().isEmpty()) {
            String deptName = request.getDepartment().trim();
            department = departmentRepository.findByNameIgnoreCase(deptName)
                    .or(() -> departmentRepository.findByCodeIgnoreCase(deptName))
                    .orElseThrow(() -> new ApiException("Department not found with name: " + deptName, HttpStatus.BAD_REQUEST));
            if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
                throw new ApiException("Selected department is inactive: " + department.getName(), HttpStatus.BAD_REQUEST);
            }
        }

        RoleType role = request.getRole() != null ? request.getRole() : RoleType.STUDENT;
        if (role == RoleType.SUPER_ADMIN && (actor == null || actor.getRole() != RoleType.SUPER_ADMIN)) {
            throw new ApiException("Only Super Administrators can create Super Administrator accounts", HttpStatus.FORBIDDEN);
        }

        User user = new User();
        user.setUserReference(generateUniqueUserReference(resolvePrefix(role)));
        user.setName(request.getName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setStatus(STATUS_ACTIVE);
        user.setDepartment(department);
        user.setRollNumber(rollNumber);
        user.setEnrollmentNumber(request.getEnrollmentNumber() != null ? request.getEnrollmentNumber().trim() : null);
        user.setCourse(request.getCourse() != null ? request.getCourse().trim() : null);
        user.setSemester(request.getSemester() != null ? request.getSemester().trim() : null);
        user.setSection(request.getSection() != null ? request.getSection().trim() : null);
        user.setPhone(request.getPhone() != null && !request.getPhone().trim().isEmpty() ? request.getPhone().trim() : null);
        user.setPasswordChangeRequired(false);
        if (request.getDateOfBirth() != null) {
            user.setDateOfBirth(request.getDateOfBirth());
        }
        if (request.getSecurityQuestion() != null && !request.getSecurityQuestion().trim().isEmpty()) {
            user.setSecurityQuestion(request.getSecurityQuestion().trim());
        }
        if (request.getSecurityAnswer() != null && !request.getSecurityAnswer().trim().isEmpty()) {
            user.setSecurityAnswerHash(passwordEncoder.encode(request.getSecurityAnswer().trim().toLowerCase()));
        }
        if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
            user.setPhone(request.getPhone().trim());
        }

        User savedUser = userRepository.saveAndFlush(user);

        if (emailService != null) {
            try {
                emailService.sendCredentialsNotification(savedUser.getEmail(), savedUser.getName(), role.name(), password);
            } catch (Exception ex) {
                log.warn("Optional credentials email dispatch failed for {}: {}", maskEmail(normalizedEmail), ex.getMessage());
            }
        }

        if (auditService != null) {
            auditService.recordEvent("USER_CREATED", "USER", savedUser.getUserReference(), actor,
                    "Admin provisioned user: role=" + role.name() + ", email=" + normalizedEmail);
        }

        UserResponse userResponse = UserResponse.fromEntity(savedUser);
        userResponse.setTemporaryPassword(password);
        return userResponse;
    }

    private String generateTemporaryPassword() {
        return "Civnexa@" + (100000 + SECURE_RANDOM.nextInt(900000)) + "!";
    }

    /**
     * Allows a SUPER_ADMIN to reset a user's password (e.g., legacy accounts or locked-out users)
     * and returns a one-time temporaryPassword in the response DTO without persisting plaintext.
     */
    @Transactional
    public UserResponse adminResetUserPassword(Long id, String newPassword, User actor) {
        if (id == null) {
            throw new ApiException("User ID cannot be null", HttpStatus.BAD_REQUEST);
        }
        if (actor == null || actor.getRole() != RoleType.SUPER_ADMIN) {
            throw new ApiException("Only Super Administrators can reset user passwords", HttpStatus.FORBIDDEN);
        }

        User target = userRepository.findById(id)
                .orElseThrow(() -> new ApiException("User not found with ID: " + id, HttpStatus.NOT_FOUND));

        if ("ADM-ROOT-001".equalsIgnoreCase(target.getUserReference())) {
            throw new ApiException("The platform root administrator account (ADM-ROOT-001) password cannot be reset via this endpoint.", HttpStatus.FORBIDDEN);
        }

        String passwordToSet = (newPassword != null && !newPassword.trim().isEmpty())
                ? newPassword.trim()
                : generateTemporaryPassword();
        PasswordValidator.validate(passwordToSet);

        target.setPasswordHash(passwordEncoder.encode(passwordToSet));
        target.setPasswordChangeRequired(false);
        User savedUser = userRepository.saveAndFlush(target);

        if (auditService != null) {
            auditService.recordEvent("ADMIN_PASSWORD_RESET", "USER", savedUser.getUserReference(), actor,
                    "Super Admin reset password for user: email=" + savedUser.getEmail());
        }

        UserResponse userResponse = UserResponse.fromEntity(savedUser);
        userResponse.setTemporaryPassword(passwordToSet);
        return userResponse;
    }

    /**
     * Safely deletes a user record, strictly guarding root admin, active caller, and linked integrity records.
     */
    @Transactional
    public void deleteUser(Long id, User actor) {
        if (id == null) {
            throw new ApiException("User ID cannot be null", HttpStatus.BAD_REQUEST);
        }
        User target = userRepository.findById(id)
                .orElseThrow(() -> new ApiException("User not found with ID: " + id, HttpStatus.NOT_FOUND));

        // Protection 1: Root Admin account cannot be deleted
        if ("ADM-ROOT-001".equalsIgnoreCase(target.getUserReference())) {
            throw new ApiException("The platform root administrator account (ADM-ROOT-001) cannot be deleted.", HttpStatus.FORBIDDEN);
        }

        // Protection 2: Cannot delete currently logged in admin
        if (actor != null && target.getId().equals(actor.getId())) {
            throw new ApiException("You cannot delete your own active administrator account.", HttpStatus.BAD_REQUEST);
        }

        // Protection 3: Check linked entities that prevent safe deletion
        java.util.List<String> blockers = new java.util.ArrayList<>();
        if (caseRepository != null && (caseRepository.existsByStudent(target) || caseRepository.existsByReporter(target) || caseRepository.existsByAssignedTo(target))) {
            blockers.add("linked case records");
        }
        if (evidenceRepository != null && (evidenceRepository.existsByUploader(target) || evidenceRepository.existsByReviewedBy(target))) {
            blockers.add("vaulted evidence items");
        }
        if (hearingRepository != null && (hearingRepository.existsByScheduledBy(target) || hearingRepository.existsByPresidingAuthority(target))) {
            blockers.add("scheduled hearings");
        }
        if (referralRepository != null && (referralRepository.existsByStudent(target) || referralRepository.existsByCounselor(target) || referralRepository.existsByReferredBy(target))) {
            blockers.add("counseling referrals");
        }
        if (appealRepository != null && (appealRepository.existsByAppellant(target) || appealRepository.existsByAssignedReviewer(target))) {
            blockers.add("appellate petitions");
        }

        if (!blockers.isEmpty()) {
            throw new ApiException(
                    "Cannot delete user " + target.getUserReference() + " (" + target.getName() + ") because they have " +
                            String.join(", ", blockers) + ". To revoke system access safely, deactivate this user instead.",
                    HttpStatus.BAD_REQUEST
            );
        }

        // Clean up orphanable email verification records before user deletion
        if (emailVerificationRepository != null) {
            emailVerificationRepository.deleteByEmail(target.getEmail());
        }

        try {
            userRepository.delete(target);
            userRepository.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ApiException(
                    "Cannot delete user " + target.getUserReference() + " due to existing database integrity constraints. Please deactivate this user instead.",
                    HttpStatus.BAD_REQUEST
            );
        }

        if (auditService != null) {
            auditService.recordEvent("USER_DELETED", "USER", target.getUserReference(), actor,
                    "Admin deleted user: email=" + target.getEmail() + ", role=" + target.getRole().name());
        }
    }

    /**
     * Admin/Dean updates an existing user.
     */
    @Transactional
    public UserResponse updateUser(Long userId, RegisterRequest request, User actor) {
        User user = userRepository.findByIdWithDepartment(userId)
                .or(() -> userRepository.findById(userId))
                .orElseThrow(() -> new ApiException("User not found with ID: " + userId, HttpStatus.NOT_FOUND));

        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            user.setName(request.getName().trim());
        }
        if (request.getEmail() != null && !request.getEmail().trim().isEmpty()) {
            String normalizedEmail = request.getEmail().trim().toLowerCase();
            if (!normalizedEmail.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw new ApiException("Email address is already in use by another user", HttpStatus.CONFLICT);
            }
            user.setEmail(normalizedEmail);
        }
        if (request.getRole() != null) {
            if ((request.getRole() == RoleType.SUPER_ADMIN || user.getRole() == RoleType.SUPER_ADMIN)
                    && (actor == null || actor.getRole() != RoleType.SUPER_ADMIN)) {
                throw new ApiException("Only Super Administrators can create or modify Super Administrator accounts", HttpStatus.FORBIDDEN);
            }
            user.setRole(request.getRole());
        }
        if (request.getDepartmentId() != null) {
            Department department = departmentRepository.findById(request.getDepartmentId())
                    .orElseThrow(() -> new ApiException("Department not found with ID: " + request.getDepartmentId(), HttpStatus.BAD_REQUEST));
            if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
                throw new ApiException("Selected department is inactive: " + department.getName(), HttpStatus.BAD_REQUEST);
            }
            user.setDepartment(department);
        } else if (request.getDepartment() != null && !request.getDepartment().trim().isEmpty()) {
            String deptName = request.getDepartment().trim();
            Department department = departmentRepository.findByNameIgnoreCase(deptName)
                    .or(() -> departmentRepository.findByCodeIgnoreCase(deptName))
                    .orElseThrow(() -> new ApiException("Department not found with name: " + deptName, HttpStatus.BAD_REQUEST));
            if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
                throw new ApiException("Selected department is inactive: " + department.getName(), HttpStatus.BAD_REQUEST);
            }
            user.setDepartment(department);
        }
        if (request.getRollNumber() != null && !request.getRollNumber().trim().isEmpty()) {
            String newRoll = request.getRollNumber().trim();
            if (newRoll.length() < 3 || newRoll.length() > 30) {
                throw new ApiException("Institutional ID / roll number must be between 3 and 30 characters", HttpStatus.BAD_REQUEST);
            }
            if (!newRoll.matches("^[a-zA-Z0-9/_-]+$")) {
                throw new ApiException("Institutional ID / roll number contains invalid characters", HttpStatus.BAD_REQUEST);
            }
            if (!newRoll.equalsIgnoreCase(user.getRollNumber()) && userRepository.existsByRollNumberIgnoreCase(newRoll)) {
                throw new ApiException("Institutional roll number is already registered to another account", HttpStatus.CONFLICT);
            }
            user.setRollNumber(newRoll);
        }
        if (request.getCourse() != null) {
            user.setCourse(request.getCourse().trim());
        }
        if (request.getSemester() != null) {
            user.setSemester(request.getSemester().trim());
        }
        if (request.getSection() != null) {
            user.setSection(request.getSection().trim());
        }
        if (request.getPhone() != null) {
            user.setPhone(request.getPhone().trim().isEmpty() ? null : request.getPhone().trim());
        }
        if (request.getPassword() != null && !request.getPassword().trim().isEmpty()) {
            PasswordValidator.validate(request.getPassword());
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        }

        User savedUser = userRepository.saveAndFlush(user);

        if (auditService != null) {
            auditService.recordEvent("USER_UPDATED", "USER", savedUser.getUserReference(), actor,
                    "Admin updated user: id=" + userId);
        }

        return UserResponse.fromEntity(savedUser);
    }

    /**
     * Searches students by query (name, rollNumber, email).
     * Masks digital ID qrToken to prevent credential leakage in public directory lookup.
     */
    @Transactional(readOnly = true)
    public List<UserResponse> searchStudents(String query) {
        List<User> students = (query == null || query.trim().isEmpty())
                ? userRepository.findByRole(RoleType.STUDENT)
                : userRepository.searchByRoleAndQuery(RoleType.STUDENT, query.trim());

        return students.stream()
                .map(u -> {
                    UserResponse response = UserResponse.fromEntity(u);
                    response.setQrToken(null);
                    return response;
                })
                .toList();
    }

    /**
     * Generates a unique user reference with format: PREFIX-YEAR-RANDOM5 (e.g. STU-2026-10492).
     * Retries up to 10 times in memory before persistence to mitigate collision with existing records.
     */
    public String generateUniqueUserReference(String prefix) {
        int currentYear = Year.now().getValue();
        for (int i = 0; i < 10; i++) {
            int randomVal = ThreadLocalRandom.current().nextInt(10000, 100000);
            String candidate = prefix + "-" + currentYear + "-" + randomVal;
            if (!userRepository.existsByUserReference(candidate)) {
                return candidate;
            }
            log.warn("User reference collision on candidate {}; retrying generation (attempt {}/10)...",
                    candidate, i + 1);
        }
        // Fallback with millisecond precision if random collisions occur
        return prefix + "-" + currentYear + "-" + (System.currentTimeMillis() % 10000000L);
    }

    /**
     * Masks an email address for privacy-compliant diagnostic logging.
     */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "[EMPTY]";
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 0) {
            return "[INVALID_EMAIL]";
        }
        String local = email.substring(0, atIndex);
        String domain = email.substring(atIndex + 1);

        String maskedLocal;
        if (local.length() <= 2) {
            maskedLocal = local.charAt(0) + "***";
        } else {
            maskedLocal = local.charAt(0) + "***" + local.charAt(local.length() - 1);
        }
        return maskedLocal + "@" + domain;
    }
}
