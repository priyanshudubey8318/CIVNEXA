package com.civnexa.service;

import com.civnexa.dto.ImportResultResponse;
import com.civnexa.dto.UserResponse;
import com.civnexa.entity.Department;
import com.civnexa.entity.ImportJob;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.ImportFileFormat;
import com.civnexa.entity.enums.ImportStatus;
import com.civnexa.entity.enums.ImportType;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.ImportJobRepository;
import com.civnexa.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
public class UserImportService {

    private static final Logger log = LoggerFactory.getLogger(UserImportService.class);

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;
    private final ImportJobRepository importJobRepository;
    private final ObjectMapper objectMapper;
    private EmailService emailService;

    @Autowired(required = false)
    public void setEmailService(EmailService emailService) {
        this.emailService = emailService;
    }

    @Autowired
    public UserImportService(UserRepository userRepository,
                             DepartmentRepository departmentRepository,
                             PasswordEncoder passwordEncoder,
                             AuthService authService,
                             AuditService auditService,
                             @org.springframework.lang.Nullable PlatformTransactionManager transactionManager,
                             @org.springframework.lang.Nullable ImportJobRepository importJobRepository,
                             @org.springframework.lang.Nullable ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.auditService = auditService;
        this.transactionTemplate = (transactionManager != null) ? new TransactionTemplate(transactionManager) : null;
        this.importJobRepository = importJobRepository;
        this.objectMapper = (objectMapper != null) ? objectMapper : new ObjectMapper();
    }

    public UserImportService(UserRepository userRepository,
                             DepartmentRepository departmentRepository,
                             PasswordEncoder passwordEncoder,
                             AuthService authService,
                             AuditService auditService,
                             @org.springframework.lang.Nullable ObjectMapper objectMapper) {
        this(userRepository, departmentRepository, passwordEncoder, authService, auditService, null, null, objectMapper);
    }

    /**
     * Processes bulk user upload from CSV, XLSX, or JSON files.
     * Evaluates rows independently so failures do not roll back valid rows.
     */
    public ImportResultResponse importUsers(MultipartFile file, User actor) {
        if (file == null || file.isEmpty()) {
            throw new ApiException("Uploaded file is empty or missing", HttpStatus.BAD_REQUEST);
        }

        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "import";
        String lowerFilename = originalFilename.toLowerCase();

        byte[] fileBytes;
        String checksum;
        try {
            fileBytes = file.getBytes();
            checksum = calculateSha256(fileBytes);
        } catch (Exception e) {
            throw new ApiException("Failed to read uploaded file: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }

        ImportFileFormat fileFormat;
        List<Map<String, String>> rows;
        try {
            if (lowerFilename.endsWith(".csv")) {
                fileFormat = ImportFileFormat.CSV;
                rows = parseCsv(fileBytes);
            } else if (lowerFilename.endsWith(".xlsx") || lowerFilename.endsWith(".xls")) {
                fileFormat = ImportFileFormat.XLSX;
                rows = parseExcel(fileBytes);
            } else if (lowerFilename.endsWith(".json")) {
                fileFormat = ImportFileFormat.JSON;
                rows = parseJson(fileBytes);
            } else {
                throw new ApiException("Unsupported file format. Please upload CSV (.csv), Excel (.xlsx), or JSON (.json)",
                        HttpStatus.BAD_REQUEST);
            }
        } catch (ApiException ae) {
            throw ae;
        } catch (Exception e) {
            log.error("Failed to parse file: {}", e.getMessage(), e);
            throw new ApiException("Error parsing import file: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }

        ImportResultResponse result = new ImportResultResponse(
                originalFilename,
                checksum,
                rows.size(),
                0,
                0
        );

        Set<String> batchEmails = new HashSet<>();
        Set<String> batchRolls = new HashSet<>();

        int rowNumber = 1;
        for (Map<String, String> row : rows) {
            rowNumber++;
            String name = getField(row, "name", "full_name", "student_name");
            if (name == null || name.isBlank()) {
                String firstName = getField(row, "first_name", "firstname", "first");
                String lastName = getField(row, "last_name", "lastname", "last");
                if (firstName != null && !firstName.isBlank()) {
                    name = (lastName != null && !lastName.isBlank()) ? firstName.trim() + " " + lastName.trim() : firstName.trim();
                }
            }

            String email = getField(row, "email", "email_address", "mail", "institutional_email", "official_email");
            String rollNumber = getField(row, "roll_number", "rollnumber", "roll_no", "roll", "institutional_id", "institutionalid", "inst_id", "employee_id", "employeeid", "id_number", "id");
            String enrollmentNumber = getField(row, "enrollment_number", "enrollment", "reg_no", "registration_number");
            String roleStr = getField(row, "role", "role_type", "user_role", "account_role");
            String deptStr = getField(row, "department", "dept", "department_code", "dept_code", "department_id", "dept_id", "department_name");
            String course = getField(row, "course", "program", "branch");
            String semester = getField(row, "semester", "sem");
            String section = getField(row, "section", "sec");
            String password = getField(row, "password", "temp_password");

            String identifier = (email != null && !email.isBlank()) ? email.trim() : ((rollNumber != null && !rollNumber.isBlank()) ? rollNumber.trim() : "Row #" + rowNumber);

            // Validation 1: Name
            if (name == null || name.trim().isEmpty()) {
                result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Name is required"));
                result.setFailureCount(result.getFailureCount() + 1);
                continue;
            }

            // Validation 2: Email format
            if (email == null || email.trim().isEmpty() || !email.trim().matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
                result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Valid institutional email is required"));
                result.setFailureCount(result.getFailureCount() + 1);
                continue;
            }

            // Validation 3: Email uniqueness (in-batch + database)
            String normalizedEmail = email.trim().toLowerCase();
            if (batchEmails.contains(normalizedEmail)) {
                result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Duplicate email in import file: " + normalizedEmail));
                result.setFailureCount(result.getFailureCount() + 1);
                continue;
            }
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Email is already registered: " + normalizedEmail));
                result.setFailureCount(result.getFailureCount() + 1);
                continue;
            }
            batchEmails.add(normalizedEmail);

            // Validation 4: Roll number / Institutional ID format and uniqueness
            String normalizedRoll = (rollNumber != null && !rollNumber.isBlank()) ? rollNumber.trim() : null;
            if (normalizedRoll != null) {
                if (normalizedRoll.length() < 3 || normalizedRoll.length() > 30) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Institutional roll number must be between 3 and 30 characters"));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
                if (!normalizedRoll.matches("^[a-zA-Z0-9/_-]+$")) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Institutional roll number contains invalid characters"));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
                String rollLower = normalizedRoll.toLowerCase();
                if (batchRolls.contains(rollLower)) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Duplicate roll number in import file: " + normalizedRoll));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
                if (userRepository.existsByRollNumberIgnoreCase(normalizedRoll)) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Roll number is already registered: " + normalizedRoll));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
                batchRolls.add(rollLower);
            }

            // Validation 5: Role
            RoleType role = RoleType.STUDENT;
            if (roleStr != null && !roleStr.isBlank()) {
                try {
                    role = RoleType.valueOf(roleStr.trim().toUpperCase());
                } catch (IllegalArgumentException e) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Invalid role specified: " + roleStr));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
            }

            // Validation 6: Department resolution
            Department department = null;
            if (deptStr != null && !deptStr.isBlank()) {
                String trimmedDept = deptStr.trim();
                // 1. Try numeric ID
                try {
                    Long deptId = Long.parseLong(trimmedDept);
                    department = departmentRepository.findById(deptId).orElse(null);
                } catch (NumberFormatException ignored) {
                }
                // 2. Try code
                if (department == null) {
                    department = departmentRepository.findByCodeIgnoreCase(trimmedDept).orElse(null);
                }
                // 3. Try name
                if (department == null) {
                    department = departmentRepository.findByNameIgnoreCase(trimmedDept).orElse(null);
                }

                if (department == null) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Department not found: " + trimmedDept));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                } else if (!"ACTIVE".equalsIgnoreCase(department.getStatus())) {
                    result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Department is inactive: " + department.getName()));
                    result.setFailureCount(result.getFailureCount() + 1);
                    continue;
                }
            }

            String userPrefix;
            switch (role) {
                case FACULTY -> userPrefix = "FAC";
                case STAFF -> userPrefix = "STF";
                case HOD -> userPrefix = "HOD";
                case DEAN -> userPrefix = "DEN";
                case COORDINATOR -> userPrefix = "CRD";
                case COMMITTEE_MEMBER -> userPrefix = "CMT";
                case SUPER_ADMIN -> userPrefix = "ADM";
                default -> userPrefix = "STU";
            }

            String userReference = authService.generateUniqueUserReference(userPrefix);
            String rawPassword = (password != null && !password.isBlank()) ? password.trim() : "CivnexaWelcome2026!";
            String passwordHash = passwordEncoder.encode(rawPassword);

            User user = new User();
            user.setUserReference(userReference);
            user.setName(name.trim());
            user.setEmail(normalizedEmail);
            user.setPasswordHash(passwordHash);
            user.setRole(role);
            user.setDepartment(department);
            user.setStatus(AuthService.STATUS_ACTIVE); // Pre-approved by administrative bulk import
            user.setRollNumber(normalizedRoll);
            user.setEnrollmentNumber(enrollmentNumber != null && !enrollmentNumber.isBlank() ? enrollmentNumber.trim() : null);
            user.setCourse(course != null && !course.isBlank() ? course.trim() : null);
            user.setSemester(semester != null && !semester.isBlank() ? semester.trim() : null);
            user.setSection(section != null && !section.isBlank() ? section.trim() : null);

            try {
                User toSave = user;
                User saved;
                if (transactionTemplate != null) {
                    saved = transactionTemplate.execute(status -> userRepository.saveAndFlush(toSave));
                } else {
                    saved = userRepository.saveAndFlush(toSave);
                }
                result.getImportedUsers().add(UserResponse.fromEntity(saved));
                result.setSuccessCount(result.getSuccessCount() + 1);

                if (emailService != null) {
                    try {
                        emailService.sendCredentialsNotification(saved.getEmail(), saved.getName(), saved.getRole().name(), rawPassword);
                    } catch (Exception ex) {
                        log.warn("Failed to dispatch credentials email for imported user {}: {}", saved.getEmail(), ex.getMessage());
                    }
                }
            } catch (Exception ex) {
                String errMsg = ex.getMessage();
                if (ex.getCause() != null && ex.getCause().getMessage() != null) {
                    errMsg = ex.getCause().getMessage();
                }
                result.getErrors().add(new ImportResultResponse.RowError(rowNumber, identifier, "Database save error: " + errMsg));
                result.setFailureCount(result.getFailureCount() + 1);
            }
        }

        result.setTotalRows(rows.size());
        result.setSuccessfulRows(result.getSuccessCount());
        result.setFailedRows(result.getFailureCount());
        result.setChecksumSha256(checksum);

        // Record persistent ImportJob entity if repository is available
        if (importJobRepository != null) {
            try {
                String jobRef = "JOB-IMP-" + System.currentTimeMillis();
                ImportJob job = new ImportJob(
                        jobRef,
                        actor,
                        ImportType.GENERAL_USERS,
                        originalFilename,
                        fileFormat,
                        (long) fileBytes.length
                );
                job.setFileChecksum(checksum);
                job.setTotalRecords(rows.size());
                job.setProcessedRecords(result.getSuccessCount());
                job.setFailedRecords(result.getFailureCount());
                job.setStatus(result.getFailureCount() == 0 ? ImportStatus.COMPLETED : (result.getSuccessCount() > 0 ? ImportStatus.PARTIALLY_COMPLETED : ImportStatus.FAILED));
                job.setCompletedAt(Instant.now());
                importJobRepository.save(job);
            } catch (Exception e) {
                log.warn("Failed to record ImportJob in database: {}", e.getMessage());
            }
        }

        if (auditService != null) {
            auditService.recordEvent(
                    "BULK_USER_IMPORT",
                    "IMPORT_BATCH",
                    checksum.substring(0, Math.min(16, checksum.length())),
                    actor,
                    String.format("Imported file %s (%d success, %d failure)", originalFilename, result.getSuccessCount(), result.getFailureCount())
            );
        }

        log.info("Bulk user import processed for {}: {} success, {} failures",
                originalFilename, result.getSuccessCount(), result.getFailureCount());

        return result;
    }

    private List<Map<String, String>> parseCsv(byte[] bytes) throws Exception {
        List<Map<String, String>> list = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setIgnoreHeaderCase(true).setTrim(true).build().parse(reader)) {
            for (CSVRecord record : parser) {
                Map<String, String> row = new HashMap<>();
                for (String header : parser.getHeaderNames()) {
                    row.put(header.trim().toLowerCase().replace(" ", "_").replace("-", "_"), record.get(header));
                }
                list.add(row);
            }
        }
        return list;
    }

    private List<Map<String, String>> parseExcel(byte[] bytes) throws Exception {
        List<Map<String, String>> list = new ArrayList<>();
        try (InputStream is = new java.io.ByteArrayInputStream(bytes);
             Workbook workbook = WorkbookFactory.create(is)) {
            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();
            if (!rowIterator.hasNext()) {
                return list;
            }

            Row headerRow = rowIterator.next();
            List<String> headers = new ArrayList<>();
            for (Cell cell : headerRow) {
                headers.add(getCellValueAsString(cell).trim().toLowerCase().replace(" ", "_").replace("-", "_"));
            }

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();
                Map<String, String> rowMap = new HashMap<>();
                boolean hasContent = false;
                for (int i = 0; i < headers.size(); i++) {
                    Cell cell = row.getCell(i, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String val = cell != null ? getCellValueAsString(cell) : "";
                    if (!val.isBlank()) {
                        hasContent = true;
                    }
                    rowMap.put(headers.get(i), val);
                }
                if (hasContent) {
                    list.add(rowMap);
                }
            }
        }
        return list;
    }

    private List<Map<String, String>> parseJson(byte[] bytes) throws Exception {
        List<Map<String, Object>> rawList = objectMapper.readValue(bytes, new TypeReference<>() {});
        List<Map<String, String>> list = new ArrayList<>();
        for (Map<String, Object> map : rawList) {
            Map<String, String> row = new HashMap<>();
            for (Map.Entry<String, Object> e : map.entrySet()) {
                row.put(e.getKey().trim().toLowerCase().replace(" ", "_").replace("-", "_"), e.getValue() != null ? e.getValue().toString() : "");
            }
            list.add(row);
        }
        return list;
    }

    private String getCellValueAsString(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getDateCellValue().toString();
                }
                double val = cell.getNumericCellValue();
                if (val == (long) val) {
                    yield String.valueOf((long) val);
                }
                yield String.valueOf(val);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private String getField(Map<String, String> map, String... keys) {
        for (String k : keys) {
            String norm = k.toLowerCase().replace(" ", "_").replace("-", "_");
            if (map.containsKey(norm) && map.get(norm) != null && !map.get(norm).isBlank()) {
                return map.get(norm).trim();
            }
            String stripped = norm.replace("_", "");
            for (Map.Entry<String, String> entry : map.entrySet()) {
                String entryStripped = entry.getKey().toLowerCase().replace(" ", "").replace("_", "").replace("-", "");
                if (entryStripped.equals(stripped) && entry.getValue() != null && !entry.getValue().isBlank()) {
                    return entry.getValue().trim();
                }
            }
        }
        return null;
    }

    private String calculateSha256(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data);
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
