package com.civnexa.service;

import com.civnexa.dto.CaseDTO;
import com.civnexa.dto.EvidenceDTO;
import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.*;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class CaseIncidentCreationIntegrationTests {

    @Autowired
    private CaseService caseService;

    @Autowired
    private EvidenceService evidenceService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    private User studentUser;
    private User facultyUser;
    private User superAdminUser;
    private Department cseDept;
    private Department mcaDept;

    @BeforeEach
    void setUp() {
        cseDept = departmentRepository.findByCode("CSE").orElseGet(() -> {
            Department d = new Department();
            d.setCode("CSE");
            d.setName("Computer Science & Engineering");
            d.setStatus("ACTIVE");
            return departmentRepository.saveAndFlush(d);
        });

        mcaDept = departmentRepository.findByCode("MCA").orElseGet(() -> {
            Department d = new Department();
            d.setCode("MCA");
            d.setName("Master of Computer Applications");
            d.setStatus("ACTIVE");
            return departmentRepository.saveAndFlush(d);
        });

        studentUser = userRepository.findByEmailIgnoreCase("student.incident.audit@civnexa.edu").orElseGet(() -> {
            User u = new User();
            u.setUserReference("STU-2026-INC-01");
            u.setName("Incident Test Student");
            u.setEmail("student.incident.audit@civnexa.edu");
            u.setPasswordHash("$2a$10$dummyHashForIncidentAuditTestingOnlyXXXX");
            u.setRole(RoleType.STUDENT);
            u.setStatus(AuthService.STATUS_ACTIVE);
            u.setDepartment(cseDept);
            u.setRollNumber("ROLL-INC-001");
            return userRepository.saveAndFlush(u);
        });

        facultyUser = userRepository.findByEmailIgnoreCase("faculty.incident.audit@civnexa.edu").orElseGet(() -> {
            User u = new User();
            u.setUserReference("FAC-2026-INC-02");
            u.setName("Incident Test Faculty");
            u.setEmail("faculty.incident.audit@civnexa.edu");
            u.setPasswordHash("$2a$10$dummyHashForIncidentAuditTestingOnlyXXXX");
            u.setRole(RoleType.FACULTY);
            u.setStatus(AuthService.STATUS_ACTIVE);
            u.setDepartment(mcaDept);
            return userRepository.saveAndFlush(u);
        });

        superAdminUser = userRepository.findByEmailIgnoreCase("admin.incident.audit@civnexa.edu").orElseGet(() -> {
            User u = new User();
            u.setUserReference("ADM-2026-INC-03");
            u.setName("Incident Test Admin");
            u.setEmail("admin.incident.audit@civnexa.edu");
            u.setPasswordHash("$2a$10$dummyHashForIncidentAuditTestingOnlyXXXX");
            u.setRole(RoleType.SUPER_ADMIN);
            u.setStatus(AuthService.STATUS_ACTIVE);
            return userRepository.saveAndFlush(u);
        });
    }

    @Test
    @DisplayName("STUDENT creates an incident: CX- reference generated, student linked, status PENDING_VERIFICATION")
    void testStudentCreatesIncidentSuccessfully() {
        CaseDTO.CreateRequest request = new CaseDTO.CreateRequest();
        request.setTitle("Campus Safety Issue in Central Quad");
        request.setCaseType(CaseType.INCIDENT);
        request.setCategory(CaseCategory.CAMPUS_SAFETY);
        request.setSubcategory("Hostile Environment Complaint");
        request.setPriority(Priority.HIGH);
        request.setLocation("Central Quadrangle Block C");
        request.setSummary("Disruptive gathering blocking library entrance after curfew.");
        request.setIncidentDate(Instant.now());
        request.setIncidentTime("22:15");
        request.setDepartmentId(cseDept.getId());

        CaseDTO.DetailResponse response = caseService.createCase(request, studentUser);

        assertThat(response).isNotNull();
        assertThat(response.getCaseNumber()).startsWith("CX-");
        assertThat(response.getTitle()).isEqualTo("Campus Safety Issue in Central Quad");
        assertThat(response.getStatus()).isEqualTo(CaseStatus.PENDING_VERIFICATION);
        assertThat(response.getDepartmentName()).isEqualTo("Computer Science & Engineering");
        assertThat(response.getStudent()).isNotNull();
        assertThat(response.getStudent().getEmail()).isEqualTo("student.incident.audit@civnexa.edu");
        assertThat(response.getReporter()).isNotNull();
        assertThat(response.getReporter().getEmail()).isEqualTo("student.incident.audit@civnexa.edu");
    }

    @Test
    @DisplayName("FACULTY creates incident against specific student with evidence attachment")
    void testFacultyCreatesIncidentWithEvidenceAttachment() {
        CaseDTO.CreateRequest request = new CaseDTO.CreateRequest();
        request.setTitle("Unauthorized Electronic Device in Exam Hall");
        request.setCaseType(CaseType.INCIDENT);
        request.setCategory(CaseCategory.EXAM_INCIDENT);
        request.setPriority(Priority.CRITICAL);
        request.setLocation("Hall 402");
        request.setSummary("Smartwatch discovered during end-semester mathematics examination.");
        request.setDepartmentId(mcaDept.getId());
        request.setStudentRollOrEmail(studentUser.getRollNumber());

        CaseDTO.DetailResponse createdCase = caseService.createCase(request, facultyUser);
        assertThat(createdCase.getCaseNumber()).startsWith("CX-");
        assertThat(createdCase.getStudent().getRollNumber()).isEqualTo("ROLL-INC-001");

        // Attach supporting evidence
        MockMultipartFile evidenceFile = new MockMultipartFile(
                "file",
                "smartwatch_confiscation.jpg",
                "image/jpeg",
                "CONFISCATED_ITEM_IMAGE_BYTES_2026".getBytes(StandardCharsets.UTF_8)
        );

        EvidenceDTO.Response evidenceResponse = evidenceService.uploadEvidence(
                createdCase.getCaseNumber(),
                evidenceFile,
                facultyUser
        );

        assertThat(evidenceResponse).isNotNull();
        assertThat(evidenceResponse.getEvidenceReference()).startsWith("EV-");
        assertThat(evidenceResponse.getFileName()).isEqualTo("smartwatch_confiscation.jpg");
        assertThat(evidenceResponse.getSha256Checksum()).isNotBlank();
        assertThat(evidenceResponse.getCaseNumber()).isEqualTo(createdCase.getCaseNumber());
    }

    @Test
    @DisplayName("SUPER_ADMIN creates incident with dynamic department resolution by code")
    void testSuperAdminCreatesIncidentWithDepartmentCodeResolution() {
        CaseDTO.CreateRequest request = new CaseDTO.CreateRequest();
        request.setTitle("Vandalism in Engineering Computer Lab");
        request.setCaseType(CaseType.INCIDENT);
        request.setCategory(CaseCategory.DISCIPLINE);
        request.setPriority(Priority.MEDIUM);
        request.setLocation("Lab 201");
        request.setSummary("Damaged monitor screen discovered by lab technician.");
        request.setDepartmentCode("CSE");

        CaseDTO.DetailResponse response = caseService.createCase(request, superAdminUser);
        assertThat(response.getCaseNumber()).startsWith("CX-");
        assertThat(response.getDepartmentName()).isEqualTo("Computer Science & Engineering");
    }

    @Test
    @DisplayName("Validation failure: null request throws ApiException")
    void testNullRequestThrowsException() {
        assertThrows(ApiException.class, () -> caseService.createCase(null, superAdminUser));
    }
}
